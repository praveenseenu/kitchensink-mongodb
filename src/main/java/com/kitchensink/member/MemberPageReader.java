package com.kitchensink.member;

import static org.springframework.data.mongodb.core.query.Criteria.where;

import java.util.ArrayList;
import java.util.List;

import com.kitchensink.member.MemberOrder.Field;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/**
 * Reads the member list one page at a time. Each page starts from the last member seen, found through
 * an index, so page 10,000 costs the same as page 1. Skipping rows would read all earlier pages.
 */
@Component
public class MemberPageReader {

    private final MongoOperations mongo;

    public MemberPageReader(MongoOperations mongo) {
        this.mongo = mongo;
    }

    MemberPage first(MemberOrder order, int size) {
        List<Member> found = find(new Criteria(), order.field(), order.descending(), size + 1);
        boolean more = found.size() > size;
        return page(more ? found.subList(0, size) : found, order, false, more);
    }

    MemberPage after(MemberCursor cursor, MemberOrder order, int size) {
        List<Member> found = find(beyond(cursor, order.descending()), order.field(), order.descending(), size + 1);
        boolean more = found.size() > size;
        return page(more ? found.subList(0, size) : found, order, true, more);
    }

    MemberPage before(MemberCursor cursor, MemberOrder order, int size) {
        // Read backwards from the cursor, then put the page back in order.
        boolean backwards = !order.descending();
        List<Member> found = find(beyond(cursor, backwards), order.field(), backwards, size + 1);
        boolean more = found.size() > size;
        return page((more ? found.subList(0, size) : found).reversed(), order, more, true);
    }

    /** A page that begins with the given member. */
    MemberPage startingAt(Member member, MemberOrder order, int size) {
        MemberPage rest = after(MemberCursor.of(member, order.field()), order, size - 1);
        List<Member> members = new ArrayList<>(List.of(member));
        members.addAll(rest.members());
        return page(members, order, true, rest.next() != null);
    }

    /**
     * An exact count. The faster estimate comes from metadata, which stays wrong on a node that crashed.
     */
    long count() {
        return mongo.exactCount(new Query(), Member.class);
    }

    private static Criteria beyond(MemberCursor cursor, boolean descending) {
        String property = cursor.field().property;
        Criteria further = beyond(where(property), cursor.value(), descending);
        return cursor.field().unique ? further : new Criteria().orOperator(further,
                beyond(where(property).is(cursor.value()).and("_id"), cursor.id(), descending));
    }

    private static Criteria beyond(Criteria property, Object value, boolean descending) {
        return descending ? property.lt(value) : property.gt(value);
    }

    private List<Member> find(Criteria criteria, Field field, boolean descending, int limit) {
        Direction direction = descending ? Direction.DESC : Direction.ASC;
        Sort sort = field.unique ? Sort.by(direction, field.property) : Sort.by(direction, field.property, "_id");
        return mongo.find(new Query(criteria).with(sort).limit(limit), Member.class);
    }

    private static MemberPage page(List<Member> members, MemberOrder order, boolean hasPrevious, boolean hasNext) {
        if (members.isEmpty()) {
            return new MemberPage(List.of(), null, null);
        }
        return new MemberPage(members,
                hasPrevious ? MemberCursor.of(members.getFirst(), order.field()).encode() : null,
                hasNext ? MemberCursor.of(members.getLast(), order.field()).encode() : null);
    }
}
