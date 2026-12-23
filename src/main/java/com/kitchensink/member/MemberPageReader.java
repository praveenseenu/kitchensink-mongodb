package com.kitchensink.member;

import static org.springframework.data.mongodb.core.query.Criteria.where;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/**
 * Reads the member list one page at a time. Each page starts from the last member seen, found through
 * the name index, so page 10,000 costs the same as page 1. Skipping rows would read all earlier pages.
 */
@Component
public class MemberPageReader {

    private final MongoOperations mongo;

    public MemberPageReader(MongoOperations mongo) {
        this.mongo = mongo;
    }

    MemberPage first(int size) {
        List<Member> found = find(new Criteria(), Direction.ASC, size + 1);
        boolean more = found.size() > size;
        return page(more ? found.subList(0, size) : found, false, more);
    }

    MemberPage after(MemberCursor cursor, int size) {
        List<Member> found = find(new Criteria().orOperator(
                where("name").gt(cursor.name()),
                where("name").is(cursor.name()).and("_id").gt(cursor.id())), Direction.ASC, size + 1);
        boolean more = found.size() > size;
        return page(more ? found.subList(0, size) : found, true, more);
    }

    MemberPage before(MemberCursor cursor, int size) {
        // Read backwards from the cursor, then put the page back in order.
        List<Member> found = find(new Criteria().orOperator(
                where("name").lt(cursor.name()),
                where("name").is(cursor.name()).and("_id").lt(cursor.id())), Direction.DESC, size + 1);
        boolean more = found.size() > size;
        return page((more ? found.subList(0, size) : found).reversed(), more, true);
    }

    /** A page that begins with the given member. */
    MemberPage startingAt(Member member, int size) {
        MemberPage rest = after(MemberCursor.of(member), size - 1);
        List<Member> members = new ArrayList<>(List.of(member));
        members.addAll(rest.members());
        return page(members, true, rest.next() != null);
    }

    /**
     * An exact count. The faster estimate comes from metadata, which stays wrong on a node that crashed.
     */
    long count() {
        return mongo.exactCount(new Query(), Member.class);
    }

    private List<Member> find(Criteria criteria, Direction direction, int limit) {
        return mongo.find(new Query(criteria).with(Sort.by(direction, "name", "_id")).limit(limit), Member.class);
    }

    private static MemberPage page(List<Member> members, boolean hasPrevious, boolean hasNext) {
        if (members.isEmpty()) {
            return new MemberPage(List.of(), null, null);
        }
        return new MemberPage(members,
                hasPrevious ? MemberCursor.of(members.getFirst()).encode() : null,
                hasNext ? MemberCursor.of(members.getLast()).encode() : null);
    }
}
