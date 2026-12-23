package com.kitchensink.member;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import java.util.List;

import com.mongodb.MongoNamespace;
import com.mongodb.client.model.RenameCollectionOptions;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.schema.JsonSchemaObject.Type;
import org.springframework.stereotype.Component;

/**
 * Applies the database-side rules for members; the counterpart of the legacy table DDL. Every step
 * can safely run again, and the application only reports ready once they have all succeeded.
 */
@Component
@Order(1)
public class MemberCollectionInitializer implements ApplicationRunner {

    static final String EMAIL_INDEX = "uk_members_email";
    static final String NUMBER_INDEX = "uk_members_number";
    static final String NAME_INDEX = "ix_members_name_id";

    private static final Logger log = LoggerFactory.getLogger(MemberCollectionInitializer.class);

    private final MongoOperations mongo;
    private final MemberNumbers numbers;

    public MemberCollectionInitializer(MongoOperations mongo, MemberNumbers numbers) {
        this.mongo = mongo;
        this.numbers = numbers;
    }

    @Override
    public void run(ApplicationArguments args) {
        replaceNumericIds();
        if (!mongo.collectionExists(Member.COLLECTION)) {
            mongo.createCollection(Member.COLLECTION);
        }
        mongo.executeCommand(new Document("collMod", Member.COLLECTION)
                .append("validator", new Document("$jsonSchema", schema())));

        var indexes = mongo.indexOps(Member.COLLECTION);
        indexes.createIndex(new Index("email", Direction.ASC).unique().named(EMAIL_INDEX));
        indexes.createIndex(new Index("number", Direction.ASC).unique().named(NUMBER_INDEX));
        indexes.createIndex(new Index("name", Direction.ASC).on("_id", Direction.ASC).named(NAME_INDEX));

        Member highest = mongo.findOne(new Query().with(Sort.by(Direction.DESC, "number")).limit(1), Member.class);
        numbers.advanceTo(highest == null ? 0 : highest.number());
    }

    /**
     * Upgrades data from version 1 of this application, where the number was the {@code _id}. An
     * {@code _id} cannot be changed, so MongoDB writes a new collection and swaps it in. If this is
     * interrupted, the old collection is still complete and the next start tries again.
     */
    private void replaceNumericIds() {
        if (!mongo.exists(query(where("_id").type(Type.INT_64)), Member.COLLECTION)) {
            return;
        }
        String upgraded = Member.COLLECTION + "_upgraded";
        mongo.getCollection(Member.COLLECTION).aggregate(List.of(
                new Document("$replaceWith", new Document("number", "$_id").append("name", "$name")
                        .append("email", "$email").append("phoneNumber", "$phoneNumber")),
                new Document("$out", upgraded))).toCollection();
        var collection = mongo.getCollection(upgraded);
        collection.renameCollection(
                new MongoNamespace(collection.getNamespace().getDatabaseName(), Member.COLLECTION),
                new RenameCollectionOptions().dropTarget(true));
        log.info("Gave existing members an ObjectId and kept their numbers");
    }

    /** Last line of defence for writers that bypass this application's own validation. */
    private static Document schema() {
        return Document.parse("""
                {
                  bsonType: "object",
                  required: ["_id", "number", "name", "email", "phoneNumber"],
                  properties: {
                    _id:         { bsonType: "objectId" },
                    number:      { bsonType: "long" },
                    name:        { bsonType: "string", minLength: 1, maxLength: 25, pattern: "^[^0-9]*$" },
                    email:       { bsonType: "string", minLength: 1 },
                    phoneNumber: { bsonType: "string", minLength: 10, maxLength: 12 },
                    migrated:    { bsonType: "bool" }
                  }
                }
                """);
    }
}
