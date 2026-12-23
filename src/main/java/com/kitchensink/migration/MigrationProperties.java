package com.kitchensink.migration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Profile;

/** Where the legacy relational database is. */
@Profile("migration")
@ConfigurationProperties("app.migration")
public record MigrationProperties(String url, String username, String password) {

    /** Keeps the password out of logs. */
    @Override
    public String toString() {
        return "MigrationProperties[url=" + url + ", username=" + username + "]";
    }
}
