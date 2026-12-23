package com.kitchensink.member;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.bson.types.ObjectId;

/** A place in the member list, which is sorted by name and then id. Clients treat the text form as opaque. */
record MemberCursor(String name, ObjectId id) {

    private static final int ID_LENGTH = 24;

    static MemberCursor of(Member member) {
        return new MemberCursor(member.name(), member.id());
    }

    static MemberCursor decode(String text) {
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(text), StandardCharsets.UTF_8);
            return new MemberCursor(decoded.substring(ID_LENGTH), new ObjectId(decoded.substring(0, ID_LENGTH)));
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new InvalidCursorException();
        }
    }

    String encode() {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((id.toHexString() + name).getBytes(StandardCharsets.UTF_8));
    }
}
