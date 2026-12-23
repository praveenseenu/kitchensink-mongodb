package com.kitchensink.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import com.kitchensink.config.MongoConfig;
import com.kitchensink.support.MongoContainerConfig;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.mongodb.core.MongoTemplate;

@DataMongoTest
@Import({MongoContainerConfig.class, MongoConfig.class, MemberCollectionInitializer.class, MemberNumbers.class,
        MemberPageReader.class, MemberService.class})
class MemberPersistenceIT {

    @Autowired
    private MongoTemplate mongo;
    @Autowired
    private MemberCollectionInitializer initializer;
    @Autowired
    private MemberNumbers numbers;
    @Autowired
    private MemberService service;

    @BeforeEach
    void freshDatabase() {
        mongo.getDb().drop();
        numbers.discardBlock();
        initializer.run(null);
    }

    @Test
    void storesAPlainDocumentWithSequentialNumbers() {
        Member jane = service.register(request("Jane", "jane@x.com"));
        assertThat(jane.number()).isEqualTo(1);
        assertThat(service.register(request("Adam", "adam@x.com")).number()).isEqualTo(2);

        assertThat(service.findById(jane.id())).isEqualTo(jane).isEqualTo(service.findByNumber(1));
        assertThat(mongo.getCollection("members").find(new Document("number", 1L)).first()).isEqualTo(
                new Document("_id", jane.id()).append("number", 1L).append("name", "Jane").append("email", "jane@x.com")
                        .append("phoneNumber", "2125551234"));
    }

    @Test
    void listsByNameThenId() {
        service.register(request("Zoe", "z@x.com"));
        service.register(request("Adam", "a1@x.com"));
        service.register(request("Adam", "a2@x.com"));

        assertThat(service.findAll()).extracting(Member::number).containsExactly(2L, 3L, 1L);
    }

    @Test
    void listingUsesTheIndexInsteadOfSortingInMemory() {
        Document plan = mongo.executeCommand(new Document("explain", new Document("find", "members")
                .append("sort", new Document("name", 1).append("_id", 1))));

        assertThat(plan.toJson()).contains(MemberCollectionInitializer.NAME_INDEX).doesNotContain("\"SORT\"");
    }

    @Test
    void simultaneousRegistrationsOfOneEmailStoreExactlyOneMember() throws Exception {
        AtomicInteger registered = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();

        runConcurrently(20, i -> {
            try {
                service.register(request("Jane", "same@x.com"));
                registered.incrementAndGet();
            } catch (EmailAlreadyRegisteredException e) {
                rejected.incrementAndGet();
            }
        });

        assertThat(registered).hasValue(1);
        assertThat(rejected).hasValue(19);
        assertThat(service.findAll()).hasSize(1);
    }

    @Test
    void simultaneousRegistrationsGetDifferentNumbersAcrossBlocks() throws Exception {
        // More than one block of 50, so several reservations happen as well.
        runConcurrently(120, i -> service.register(request("Jane", "jane" + i + "@x.com")));

        assertThat(service.findAll()).extracting(Member::number).doesNotHaveDuplicates().hasSize(120);
    }

    @Test
    void databaseRejectsInvalidDocumentsFromOtherWriters() {
        assertThatThrownBy(() -> mongo.insert(new Document("number", 1L).append("name", "J4ne"), "members"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("Document failed validation");
    }

    @Test
    void restartIsSafeAndContinuesAfterImportedNumbers() {
        mongo.insert(new Member(null, 500, "Imported", "imported@x.com", "2125551234"));

        initializer.run(null);
        initializer.run(null);

        assertThat(service.register(request("Jane", "jane@x.com")).number()).isEqualTo(501);
    }

    @Test
    void twoInstancesNeverShareNumbers() {
        MemberNumbers other = new MemberNumbers(mongo);

        assertThat(numbers.next()).isEqualTo(1);
        assertThat(other.next()).isEqualTo(51);
        assertThat(numbers.next()).isEqualTo(2);
    }

    @Test
    void importedNumbersInsideAReservedBlockAreSkipped() {
        service.register(request("Jane", "jane@x.com"));
        // Another process imports numbers this instance has already reserved.
        new MemberNumbers(mongo).advanceTo(500);
        mongo.insert(new Member(null, 2, "Imported", "imported@x.com", "2125551234"));

        assertThat(service.register(request("Adam", "adam@x.com")).number()).isEqualTo(501);
    }

    @Test
    void upgradesNumericIdsFromVersionOneWithoutLosingMembers() {
        mongo.getDb().drop();
        mongo.getCollection("members").insertMany(List.of(
                new Document("_id", 0L).append("name", "John Smith").append("email", "john@x.com")
                        .append("phoneNumber", "2125551212"),
                new Document("_id", 7L).append("name", "Jane").append("email", "jane@x.com")
                        .append("phoneNumber", "2125551234")));

        initializer.run(null);
        initializer.run(null);

        assertThat(service.findAll()).extracting(Member::number, Member::name, Member::email, Member::phoneNumber)
                .containsExactly(tuple(7L, "Jane", "jane@x.com", "2125551234"),
                        tuple(0L, "John Smith", "john@x.com", "2125551212"));
        assertThat(service.findByNumber(0).id()).isInstanceOf(ObjectId.class);
        assertThat(service.register(request("New", "new@x.com")).number()).isEqualTo(8);
        assertThat(mongo.getCollectionNames()).doesNotContain("members_upgraded");
    }

    @Test
    void pagesVisitEveryMemberOnceInBothDirections() {
        // Shared names straddle the page boundaries, so the id has to break the tie.
        for (int i = 0; i < 7; i++) {
            service.register(request(i < 5 ? "Same Name" : "Zoe", "m" + i + "@x.com"));
        }
        List<Member> all = service.findAll();

        List<Member> forwards = new ArrayList<>();
        MemberPage page = service.findPage(MemberOrder.BY_NAME, null, null, 3);
        assertThat(page.previous()).isNull();
        forwards.addAll(page.members());
        while (page.next() != null) {
            page = service.findPage(MemberOrder.BY_NAME, page.next(), null, 3);
            forwards.addAll(page.members());
        }
        assertThat(forwards).isEqualTo(all);

        page = service.findPage(MemberOrder.BY_NAME, null, page.previous(), 3);
        assertThat(page.members()).isEqualTo(all.subList(3, 6));
        page = service.findPage(MemberOrder.BY_NAME, null, page.previous(), 3);
        assertThat(page.members()).isEqualTo(all.subList(0, 3));
        assertThat(page.previous()).isNull();
        assertThat(service.count()).isEqualTo(7);
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "-id", "name", "-name", "email", "-email"})
    void everyOrderPagesForwardsAndBackwards(String sort) {
        // Email and number orders differ from the name order, and one name repeats.
        for (String person : List.of("Zoe c", "Adam d", "Mia a", "Mia e", "Bob b")) {
            String[] parts = person.split(" ");
            service.register(request(parts[0], parts[1] + "@x.com"));
        }
        MemberOrder order = MemberOrder.parse(sort);
        Comparator<Member> ascending = switch (order.field()) {
            case ID -> Comparator.comparing(Member::number);
            case NAME -> Comparator.comparing(Member::name).thenComparing(Member::id);
            case EMAIL -> Comparator.comparing(Member::email);
        };
        List<Member> expected = service.findAll().stream()
                .sorted(order.descending() ? ascending.reversed() : ascending).toList();

        MemberPage first = service.findPage(order, null, null, 2);
        MemberPage second = service.findPage(order, first.next(), null, 2);
        MemberPage third = service.findPage(order, second.next(), null, 2);

        assertThat(first.members()).isEqualTo(expected.subList(0, 2));
        assertThat(second.members()).isEqualTo(expected.subList(2, 4));
        assertThat(third.members()).isEqualTo(expected.subList(4, 5));
        assertThat(third.next()).isNull();
        assertThat(service.findPage(order, null, third.previous(), 2).members()).isEqualTo(second.members());
        assertThat(service.findPage(order, null, second.previous(), 2)).isEqualTo(first);
    }

    @Test
    void everyOrderIsReadFromAnIndex() {
        service.register(request("Jane", "jane@x.com"));

        for (Document sort : List.of(new Document("number", 1), new Document("email", -1),
                new Document("name", -1).append("_id", -1))) {
            Document plan = mongo.executeCommand(new Document("explain",
                    new Document("find", "members").append("sort", sort).append("limit", 10)));
            assertThat(plan.get("queryPlanner", Document.class).get("winningPlan", Document.class).toJson())
                    .contains("IXSCAN").doesNotContain("\"SORT\"");
        }
    }

    @Test
    void aPositionFromAnotherOrderIsRejected() {
        service.register(request("Jane", "jane@x.com"));
        service.register(request("Adam", "adam@x.com"));
        String byName = service.findPage(MemberOrder.BY_NAME, null, null, 1).next();

        assertThatThrownBy(() -> service.findPage(MemberOrder.parse("email"), byName, null, 1))
                .isInstanceOf(InvalidPageException.class);
        assertThatThrownBy(() -> MemberOrder.parse("phoneNumber")).isInstanceOf(InvalidPageException.class);
    }

    @Test
    void showsTheNewMemberEvenWhenItIsNotOnTheFirstPage() {
        for (int i = 0; i < 5; i++) {
            service.register(request("Adam", "a" + i + "@x.com"));
        }
        Member zoe = service.register(request("Zoe", "zoe@x.com"));

        MemberPage page = service.findPageShowing(zoe, 3);
        assertThat(page.members()).containsExactly(zoe);
        assertThat(page.next()).isNull();
        assertThat(service.findPage(MemberOrder.BY_NAME, null, page.previous(), 3).members()).hasSize(3).doesNotContain(zoe);
        assertThat(service.findPageShowing(service.findByNumber(1), 3)).isEqualTo(service.findPage(MemberOrder.BY_NAME, null, null, 3));
    }

    @Test
    void laterPagesReadOnlyWhatTheyReturn() {
        List<Document> many = new ArrayList<>();
        for (long i = 1; i <= 2000; i++) {
            many.add(new Document("number", i).append("name", "Name").append("email", i + "@x.com")
                    .append("phoneNumber", "2125551234"));
        }
        mongo.getCollection("members").insertMany(many);
        ObjectId late = many.get(1900).getObjectId("_id");

        Document explained = mongo.executeCommand(new Document("explain", new Document("find", "members")
                .append("filter", new Document("$or", List.of(
                        new Document("name", new Document("$gt", "Name")),
                        new Document("name", "Name").append("_id", new Document("$gt", late)))))
                .append("sort", new Document("name", 1).append("_id", 1)).append("limit", 11))
                .append("verbosity", "executionStats"));

        Document stats = explained.get("executionStats", Document.class);
        assertThat(stats.getInteger("nReturned")).isEqualTo(11);
        assertThat(stats.getInteger("totalDocsExamined")).isLessThanOrEqualTo(12);
        assertThat(stats.getInteger("totalKeysExamined")).isLessThanOrEqualTo(15);
    }

    @Test
    void madeUpPagePositionsAreRejected() {
        for (String position : List.of("", "abc", "!!!", "bm90LWFuLW9iamVjdC1pZC1hdC1hbGwh")) {
            assertThatThrownBy(() -> service.findPage(MemberOrder.BY_NAME, position, null, 3)).isInstanceOf(InvalidPageException.class);
        }
    }

    private static MemberRegistrationRequest request(String name, String email) {
        return new MemberRegistrationRequest(name, email, "2125551234");
    }

    private static void runConcurrently(int count, java.util.function.IntConsumer task) throws Exception {
        try (var executor = Executors.newFixedThreadPool(count)) {
            List<Callable<Void>> tasks = IntStream.range(0, count).<Callable<Void>>mapToObj(i -> () -> {
                task.accept(i);
                return null;
            }).toList();
            for (var result : executor.invokeAll(tasks)) {
                result.get();
            }
        }
    }
}
