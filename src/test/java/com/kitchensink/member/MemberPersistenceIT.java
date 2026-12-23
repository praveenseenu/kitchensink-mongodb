package com.kitchensink.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import com.kitchensink.config.MongoConfig;
import com.kitchensink.support.MongoContainerConfig;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.mongodb.core.MongoTemplate;

@DataMongoTest
@Import({MongoContainerConfig.class, MongoConfig.class, MemberCollectionInitializer.class, MemberIdGenerator.class,
        MemberService.class})
class MemberPersistenceIT {

    @Autowired
    private MongoTemplate mongo;
    @Autowired
    private MemberCollectionInitializer initializer;
    @Autowired
    private MemberService service;

    @BeforeEach
    void freshDatabase() {
        mongo.getDb().drop();
        initializer.run(null);
    }

    @Test
    void storesAPlainDocumentWithSequentialIds() {
        assertThat(service.register(request("Jane", "jane@x.com")).id()).isEqualTo(1);
        assertThat(service.register(request("Adam", "adam@x.com")).id()).isEqualTo(2);

        assertThat(mongo.getCollection("members").find(new Document("_id", 1L)).first()).isEqualTo(
                new Document("_id", 1L).append("name", "Jane").append("email", "jane@x.com")
                        .append("phoneNumber", "2125551234"));
    }

    @Test
    void listsByNameThenId() {
        service.register(request("Zoe", "z@x.com"));
        service.register(request("Adam", "a1@x.com"));
        service.register(request("Adam", "a2@x.com"));

        assertThat(service.findAll()).extracting(Member::id).containsExactly(2L, 3L, 1L);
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
    void simultaneousRegistrationsGetDifferentIds() throws Exception {
        runConcurrently(20, i -> service.register(request("Jane", "jane" + i + "@x.com")));

        assertThat(service.findAll()).extracting(Member::id).doesNotHaveDuplicates().hasSize(20);
    }

    @Test
    void databaseRejectsInvalidDocumentsFromOtherWriters() {
        assertThatThrownBy(() -> mongo.insert(new Document("_id", 1L).append("name", "J4ne"), "members"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("Document failed validation");
    }

    @Test
    void restartIsSafeAndContinuesAfterImportedIds() {
        mongo.insert(new Member(500L, "Imported", "imported@x.com", "2125551234"));

        initializer.run(null);
        initializer.run(null);

        assertThat(service.register(request("Jane", "jane@x.com")).id()).isEqualTo(501);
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
