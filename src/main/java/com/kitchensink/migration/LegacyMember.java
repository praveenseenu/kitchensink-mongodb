package com.kitchensink.migration;

/** A row of the legacy {@code Member} table. */
record LegacyMember(long id, String name, String email, String phoneNumber) {
}
