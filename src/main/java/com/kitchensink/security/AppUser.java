package com.kitchensink.security;

import java.util.Set;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** A login account. The username is the {@code _id}, so MongoDB already guarantees it is unique. */
@Document("users")
public record AppUser(@Id String username, String passwordHash, Set<String> roles) {
}
