package com.kitchensink.member;

import org.bson.Document;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/**
 * Applies the database-side rules for members; the counterpart of the legacy table DDL. Every step
 * can safely run again, and the application only reports ready once they have all succeeded.
 */
@Component
@Order(1)
public class MemberCollectionInitializer implements ApplicationRunner {

    static final String EMAIL_INDEX = "uk_members_email";
    static final String NAME_INDEX = "ix_members_name_id";

    private final MongoOperations mongo;
    private final MemberIdGenerator idGenerator;

    public MemberCollectionInitializer(MongoOperations mongo, MemberIdGenerator idGenerator) {
        this.mongo = mongo;
        this.idGenerator = idGenerator;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!mongo.collectionExists(Member.COLLECTION)) {
            mongo.createCollection(Member.COLLECTION);
        }
        mongo.executeCommand(new Document("collMod", Member.COLLECTION)
                .append("validator", new Document("$jsonSchema", schema())));

        var indexes = mongo.indexOps(Member.COLLECTION);
        indexes.createIndex(new Index("email", Direction.ASC).unique().named(EMAIL_INDEX));
        indexes.createIndex(new Index("name", Direction.ASC).on("_id", Direction.ASC).named(NAME_INDEX));

        Member newest = mongo.findOne(new Query().with(Sort.by(Direction.DESC, "_id")).limit(1), Member.class);
        idGenerator.advanceTo(newest == null ? 0 : newest.id());
    }

    /** Last line of defence for writers that bypass this application's own validation. */
    private static Document schema() {
        return Document.parse("""
                {
                  bsonType: "object",
                  required: ["_id", "name", "email", "phoneNumber"],
                  properties: {
                    _id:         { bsonType: "long" },
                    name:        { bsonType: "string", minLength: 1, maxLength: 25, pattern: "^[^0-9]*$" },
                    email:       { bsonType: "string", minLength: 1 },
                    phoneNumber: { bsonType: "string", minLength: 10, maxLength: 12 }
                  }
                }
                """);
    }
}
