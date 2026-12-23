package com.kitchensink.member;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A registered member as stored in MongoDB. Replaces the legacy JPA entity.
 *
 * <p>The numeric id is kept because it is part of the public REST contract
 * ({@code /rest/members/{id}}). Input validation lives on {@link MemberRegistrationRequest};
 * the collection's schema and unique index are defined in {@link MemberCollectionInitializer}.
 */
@Document(Member.COLLECTION)
public record Member(@Id Long id, String name, String email, String phoneNumber) {

    public static final String COLLECTION = "members";
}
