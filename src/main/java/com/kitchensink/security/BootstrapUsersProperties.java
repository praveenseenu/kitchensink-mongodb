package com.kitchensink.security;

import java.util.List;
import java.util.Set;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Accounts to create at startup if they do not exist yet. Empty unless configured. */
@Validated
@ConfigurationProperties("app.security")
public record BootstrapUsersProperties(@Valid @DefaultValue List<BootstrapUser> bootstrapUsers) {

    public record BootstrapUser(@NotBlank String username, @NotBlank @Size(min = 12, max = 72) String password,
            @NotEmpty Set<String> roles) {

        /** Keeps the password out of logs. */
        @Override
        public String toString() {
            return "BootstrapUser[username=" + username + ", roles=" + roles + "]";
        }
    }
}
