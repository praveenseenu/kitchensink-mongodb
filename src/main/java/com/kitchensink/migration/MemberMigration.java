package com.kitchensink.migration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.kitchensink.member.Member;
import com.kitchensink.member.MemberNumbers;
import com.mongodb.MongoBulkWriteException;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.BulkWriteOptions;
import com.mongodb.client.model.DeleteOneModel;
import com.mongodb.client.model.UpdateOneModel;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.WriteModel;
import org.bson.Document;
import org.springframework.context.annotation.Profile;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.stereotype.Component;

/**
 * Copies members from the legacy database, in batches, by writing only what differs. The first run is
 * therefore the bulk copy. Later runs catch up with rows that were added, changed or removed since,
 * so the final run before switching over is short. It can be stopped and started again at any time.
 *
 * <p>Copied members carry {@code migrated: true}. Members registered in this application do not, and
 * are never changed or removed here; a clash with one is reported instead.
 */
@Component
@Profile("migration")
public class MemberMigration {

    static final int BATCH = 1000;

    private final LegacyMemberTable legacy;
    private final MongoOperations mongo;
    private final MemberNumbers numbers;

    MemberMigration(LegacyMemberTable legacy, MongoOperations mongo, MemberNumbers numbers) {
        this.legacy = legacy;
        this.mongo = mongo;
        this.numbers = numbers;
    }

    /** Makes the copied members match the legacy table. */
    public MigrationReport synchronise() {
        if (legacy.after(Long.MIN_VALUE, 1).isEmpty() && members().find(new Document("migrated", true)).first() != null) {
            throw new IllegalStateException("The legacy table is empty but members were copied from it before. "
                    + "Stopping, because continuing would remove them all.");
        }
        numbers.advanceTo(legacy.highestId());
        return walk(true);
    }

    /** Compares every field of every row with its copy, and writes nothing. */
    public MigrationReport compare() {
        return walk(false);
    }

    private MigrationReport walk(boolean write) {
        MigrationReport report = new MigrationReport();
        long from = Long.MIN_VALUE;
        List<LegacyMember> rows;
        do {
            rows = legacy.after(from, BATCH);
            // The last batch also covers everything above it, to find copies of removed rows.
            long to = rows.size() < BATCH ? Long.MAX_VALUE : rows.getLast().id();
            List<WriteModel<Document>> writes = differences(rows, copiesBetween(from, to), report);
            if (write && !writes.isEmpty()) {
                apply(writes, report);
            }
            from = to;
        } while (rows.size() == BATCH);
        return report;
    }

    private Map<Long, Document> copiesBetween(long after, long upTo) {
        Map<Long, Document> copies = new HashMap<>();
        members().find(new Document("number", new Document("$gt", after).append("$lte", upTo)).append("migrated", true))
                .forEach(copy -> copies.put(copy.getLong("number"), copy));
        return copies;
    }

    private static List<WriteModel<Document>> differences(List<LegacyMember> rows, Map<Long, Document> copies,
            MigrationReport report) {
        List<WriteModel<Document>> writes = new ArrayList<>();
        List<WriteModel<Document>> upserts = new ArrayList<>();
        for (LegacyMember row : rows) {
            report.rows++;
            Document fields = new Document("name", row.name()).append("email", row.email())
                    .append("phoneNumber", row.phoneNumber());
            Document copy = copies.remove(row.id());
            if (copy != null && copy.entrySet().containsAll(fields.entrySet())) {
                continue;
            }
            if (copy == null) {
                report.missing++;
            } else {
                report.changed++;
            }
            upserts.add(new UpdateOneModel<>(key(row.id()), new Document("$set", fields),
                    new UpdateOptions().upsert(true)));
        }
        // Whatever is left was removed from the legacy table. Removing first frees its email address.
        report.removed += copies.size();
        copies.keySet().forEach(number -> writes.add(new DeleteOneModel<>(key(number))));
        writes.addAll(upserts);
        return writes;
    }

    private void apply(List<WriteModel<Document>> writes, MigrationReport report) {
        try {
            // Unordered: one bad row does not hold up the rest.
            members().bulkWrite(writes, new BulkWriteOptions().ordered(false));
        } catch (MongoBulkWriteException e) {
            e.getWriteErrors().forEach(error -> report.problems.add(
                    describe(writes.get(error.getIndex())) + ": " + reason(error.getCode())));
        }
    }

    private static String describe(WriteModel<Document> write) {
        return write instanceof UpdateOneModel<Document> update
                ? "Row " + ((Document) update.getFilter()).get("number") : "Removed row";
    }

    /** MongoDB's own message contains the member's data, which does not belong in a log. */
    private static String reason(int code) {
        return switch (code) {
            case 121 -> "breaks a validation rule";
            case 11000 -> "its number or email is already used by another member";
            default -> "MongoDB error " + code;
        };
    }

    private static Document key(long number) {
        return new Document("number", number).append("migrated", true);
    }

    private MongoCollection<Document> members() {
        return mongo.getCollection(Member.COLLECTION);
    }
}
