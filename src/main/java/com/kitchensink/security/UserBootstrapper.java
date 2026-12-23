package com.kitchensink.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Creates the configured accounts. Existing accounts, and their passwords, are never changed. */
@Component
@Profile("!oidc")
public class UserBootstrapper implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UserBootstrapper.class);

    private final BootstrapUsersProperties properties;
    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;

    public UserBootstrapper(BootstrapUsersProperties properties, AppUserRepository users,
            PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        for (var user : properties.bootstrapUsers()) {
            if (users.existsById(user.username())) {
                continue;
            }
            try {
                users.insert(new AppUser(user.username(), passwordEncoder.encode(user.password()), user.roles()));
                log.info("Created account '{}'", user.username());
            } catch (DuplicateKeyException e) {
                log.info("Account '{}' was just created by another instance", user.username());
            }
        }
    }
}
