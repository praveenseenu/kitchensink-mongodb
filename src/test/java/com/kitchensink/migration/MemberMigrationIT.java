package com.kitchensink.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.LongStream;

import com.kitchensink.config.MongoConfig;
import com.kitchensink.member.Member;
import com.kitchensink.member.MemberCollectionInitializer;
import com.kitchensink.member.MemberNumbers;
import com.kitchensink.support.MongoContainerConfig;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.mongodb.test.autoconfigure.DataMongoTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Copies from H2, the database the legacy application used, into a real MongoDB. */
@DataMongoTest
@Import({MongoContainerConfig.class, MongoConfig.class, MemberCollectionInitializer.class, MemberNumbers.class})
class MemberMigrationIT {

    private static final MigrationProperties H2 =
            new MigrationProperties("jdbc:h2:mem:legacy;DB_CLOSE_DELAY=-1", "sa", "sa");

    private final JdbcClient legacy =
            JdbcClient.create(new DriverManagerDataSource(H2.url(), H2.username(), H2.password()));

    @Autowired
    private MongoTemplate mongo;
    @Autowired
    private MemberCollectionInitializer initializer;
    @Autowired
    private MemberNumbers numbers;
    private MemberMigration migration;

    @BeforeEach
    void freshDatabases() {
        mongo.getDb().drop();
        initializer.run(null);
        legacy.sql("drop table if exists Member").update();
        legacy.sql("""
                create table Member (id bigint primary key, name varchar(255), email varchar(255) unique,
                                     phone_number varchar(255))""").update();
        migration = new MemberMigration(new LegacyMemberTable(H2), mongo, numbers);
    }

    @Test
    void copiesEverythingAcrossBatchesAndKeepsTheIds() {
        // An exact multiple of the batch size, then one more, to cover both ends of a batch.
        legacyRows(0, MemberMigration.BATCH * 2L);
        assertThat(migration.synchronise().missing).isEqualTo(2000);
        assertThat(migration.compare().isIdentical()).isTrue();
        legacyRows(2000, 2001);

        assertThat(migration.synchronise()).hasToString("2001 legacy rows: 1 missing, 0 changed, 0 removed since");

        assertThat(migration.compare().isIdentical()).isTrue();
        Document copy = member(2000);
        assertThat(copy.getObjectId("_id")).isNotNull();
        copy.remove("_id");
        assertThat(copy).isEqualTo(new Document("number", 2000L).append("migrated", true).append("name", "Member")
                .append("email", "m2000@x.com").append("phoneNumber", "2125551234"));
        assertThat(numbers.next()).as("new registrations continue after the legacy ids").isGreaterThan(2000);
    }

    @Test
    void laterRunsCatchUpWithChanges() {
        legacyRows(0, 5);
        migration.synchronise();
        Object idBefore = member(1).get("_id");
        legacy.sql("update Member set name = 'Renamed' where id = 1").update();
        // The new row reuses the email address of the removed one.
        legacy.sql("delete from Member where id = 2").update();
        legacy.sql("insert into Member values (9, 'New', 'm2@x.com', '2125551234')").update();

        assertThat(migration.compare()).hasToString("5 legacy rows: 1 missing, 1 changed, 1 removed since");
        migration.synchronise();

        assertThat(migration.compare().isIdentical()).isTrue();
        assertThat(member(1)).containsEntry("name", "Renamed").containsEntry("_id", idBefore);
        assertThat(member(2)).isNull();
    }

    @Test
    void neverTouchesMembersRegisteredHere() {
        mongo.insert(new Member(null, 1, "Registered Here", "here@x.com", "2125551234"));
        mongo.insert(new Member(null, 100, "Another", "m3@x.com", "2125551234"));
        legacyRows(0, 5);

        MigrationReport report = migration.synchronise();

        assertThat(report.problems()).containsExactlyInAnyOrder(
                "Row 1: its number or email is already used by another member",
                "Row 3: its number or email is already used by another member");
        assertThat(migration.compare().isIdentical()).isFalse();
        assertThat(member(1)).containsEntry("name", "Registered Here");
        assertThat(member(100)).containsEntry("name", "Another");
        assertThat(member(4)).as("other rows are still copied").isNotNull();
    }

    @Test
    void reportsRowsThatBreakTheRulesWithoutRevealingThem() {
        legacyRows(0, 2);
        legacy.sql("insert into Member values (7, 'J4ne', 'secret@x.com', '2125551234')").update();

        assertThat(migration.synchronise().problems()).containsExactly("Row 7: breaks a validation rule");
        assertThat(migration.compare().isIdentical()).isFalse();
    }

    @Test
    void refusesToEmptyTheCollection() {
        legacyRows(0, 2);
        migration.synchronise();
        legacy.sql("delete from Member").update();

        assertThatThrownBy(() -> migration.synchronise()).hasMessageContaining("legacy table is empty");
        assertThat(member(1)).isNotNull();
    }

    private void legacyRows(long from, long to) {
        LongStream.range(from, to).forEach(id -> legacy.sql("insert into Member values (?, 'Member', ?, '2125551234')")
                .params(id, "m" + id + "@x.com").update());
    }

    private Document member(long number) {
        return mongo.getCollection(Member.COLLECTION).find(new Document("number", number)).first();
    }
}
