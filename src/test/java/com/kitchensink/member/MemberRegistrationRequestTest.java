package com.kitchensink.member;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.stream.Collectors;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MemberRegistrationRequestTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @ParameterizedTest
    @CsvSource({
            "Jane Doe,                  jane@mailinator.com, 2125551234",
            "J,                         j@x.com,             212555123456",
            "Abcdefghijklmnopqrstuvwxy, a@x.com,             +2125551234"})
    void acceptsValidInput(String name, String email, String phone) {
        assertThat(invalidFields(name, email, phone)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "null,                       jane@x.com, 2125551234,    name",
            "'',                         jane@x.com, 2125551234,    name",
            "J4ne,                       jane@x.com, 2125551234,    name",
            "Abcdefghijklmnopqrstuvwxyz, jane@x.com, 2125551234,    name",
            "Jane,                       null,       2125551234,    email",
            "Jane,                       '',         2125551234,    email",
            "Jane,                       nope,       2125551234,    email",
            "Jane,                       jane@x.com, null,          phoneNumber",
            "Jane,                       jane@x.com, 212555123,     phoneNumber",
            "Jane,                       jane@x.com, 2125551234567, phoneNumber",
            "Jane,                       jane@x.com, 21255512ab,    phoneNumber"})
    void rejectsInvalidInput(String name, String email, String phone, String invalidField) {
        assertThat(invalidFields(name, email, phone)).containsExactly(invalidField);
    }

    @Test
    void reportsEveryInvalidField() {
        assertThat(invalidFields(null, null, null)).containsExactlyInAnyOrder("name", "email", "phoneNumber");
    }

    private Set<String> invalidFields(String name, String email, String phone) {
        return validator.validate(new MemberRegistrationRequest(name, email, phone)).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }
}
