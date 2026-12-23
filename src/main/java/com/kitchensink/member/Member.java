package com.kitchensink.member;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A registered member as stored in MongoDB. Replaces the legacy JPA entity.
 *
 * <p>The {@code ObjectId} identifies the document and needs no coordination between instances. The
 * number is the legacy id: {@code /rest/members/{number}} is public, so it has to keep working.
 * Input validation lives on {@link MemberRegistrationRequest}; the collection's schema and indexes
 * are defined in {@link MemberCollectionInitializer}.
 */
@Document(Member.COLLECTION)
public record Member(@Id ObjectId id, long number, String name, String email, String phoneNumber) {

    public static final String COLLECTION = "members";
}
