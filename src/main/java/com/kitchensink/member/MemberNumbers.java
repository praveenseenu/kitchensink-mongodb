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
 * Hands out member numbers; replaces the relational sequence behind the legacy
 * {@code @GeneratedValue}. Each instance reserves a block with one atomic update and then counts in
 * memory, so the shared counter is written once per {@value #BLOCK} registrations. As with a cached
 * SQL sequence, a restart leaves a gap.
 */
@Component
public class MemberNumbers {

    static final int BLOCK = 50;

    private final MongoOperations mongo;
    private long next = 1;
    private long last = 0;

    public MemberNumbers(MongoOperations mongo) {
        this.mongo = mongo;
    }

    public synchronized long next() {
        if (next > last) {
            Counter counter = mongo.findAndModify(
                    query(where("_id").is(Member.COLLECTION)),
                    new Update().inc("value", (long) BLOCK),
                    options().returnNew(true).upsert(true),
                    Counter.class);
            last = counter.value();
            next = last - BLOCK + 1;
        }
        return next++;
    }

    /** Makes sure numbers reserved from now on are above {@code number}, e.g. before an import. */
    public void advanceTo(long number) {
        mongo.upsert(query(where("_id").is(Member.COLLECTION)), new Update().max("value", number), Counter.class);
        discardBlock();
    }

    /** Gives up the rest of the block, after finding that an import already used its numbers. */
    synchronized void discardBlock() {
        next = last + 1;
    }

    @Document("counters")
    record Counter(@Id String id, long value) {
    }
}
