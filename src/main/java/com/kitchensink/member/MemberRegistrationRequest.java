package com.kitchensink.member;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Input accepted by both the REST API and the web form. The constraints are the ones the legacy
 * {@code Member} entity declared. There is deliberately no {@code id}: clients cannot choose one.
 */
public record MemberRegistrationRequest(

        @NotNull
        @Size(min = 1, max = 25)
        @Pattern(regexp = "[^0-9]*", message = "{name_validation_message}")
        String name,

        @NotNull
        @NotEmpty
        @Email
        String email,

        @NotNull
        @Size(min = 10, max = 12)
        @Digits(fraction = 0, integer = 12)
        String phoneNumber) {

    public static MemberRegistrationRequest empty() {
        return new MemberRegistrationRequest("", "", "");
    }
}
