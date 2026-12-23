package com.kitchensink.member;

import static org.springframework.data.mongodb.core.FindAndModifyOptions.options;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * Replaces the relational sequence behind the legacy {@code @GeneratedValue}. The increment is a
 * single atomic operation, so concurrent callers never get the same id. As with a SQL sequence, a
 * failed insert leaves a gap.
 */
@Component
public class MemberIdGenerator {

    private final MongoOperations mongo;

    public MemberIdGenerator(MongoOperations mongo) {
        this.mongo = mongo;
    }

    public long next() {
        Counter counter = mongo.findAndModify(
                query(where("_id").is(Member.COLLECTION)),
                new Update().inc("value", 1L),
                options().returnNew(true).upsert(true),
                Counter.class);
        return counter.value();
    }

    /** Makes sure the next id is above {@code id}, e.g. after existing members were imported. */
    public void advanceTo(long id) {
        mongo.upsert(query(where("_id").is(Member.COLLECTION)), new Update().max("value", id), Counter.class);
    }

    @Document("counters")
    record Counter(@Id String id, long value) {
    }
}
