package com.kitchensink.member;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.kitchensink.member.MemberOrder.Field;
import org.bson.types.ObjectId;

/** A place in the member list: a member's id and the value it is sorted by. Clients treat the text form as opaque. */
record MemberCursor(Field field, Object value, ObjectId id) {

    private static final int ID_LENGTH = 24;

    static MemberCursor of(Member member, Field field) {
        Object value = switch (field) {
            case ID -> member.number();
            case NAME -> member.name();
            case EMAIL -> member.email();
        };
        return new MemberCursor(field, value, member.id());
    }

    /** Fails for a position that belongs to a list sorted by another field. */
    static MemberCursor decode(String text, Field field) {
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(text), StandardCharsets.UTF_8);
            String prefix = field.key + ":";
            if (!decoded.startsWith(prefix)) {
                throw new IllegalArgumentException("Position in another order");
            }
            String id = decoded.substring(prefix.length(), prefix.length() + ID_LENGTH);
            String value = decoded.substring(prefix.length() + ID_LENGTH);
            return new MemberCursor(field, field == Field.ID ? Long.valueOf(value) : value, new ObjectId(id));
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new InvalidPageException("Unknown page position");
        }
    }

    String encode() {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((field.key + ":" + id.toHexString() + value).getBytes(StandardCharsets.UTF_8));
    }
}
