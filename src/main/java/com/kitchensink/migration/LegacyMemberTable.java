package com.kitchensink.migration;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Component;

/** Reads the legacy table. Nothing here ever writes to it. */
@Component
@Profile("migration")
class LegacyMemberTable {

    private final JdbcClient jdbc;

    LegacyMemberTable(MigrationProperties legacy) {
        jdbc = JdbcClient.create(new DriverManagerDataSource(legacy.url(), legacy.username(), legacy.password()));
    }

    /** The next rows in id order. Starting from the last id seen avoids skipping over rows. */
    List<LegacyMember> after(long id, int limit) {
        return jdbc.sql("select id, name, email, phone_number from Member where id > ? order by id limit ?")
                .params(id, limit).query(LegacyMember.class).list();
    }

    long highestId() {
        return jdbc.sql("select coalesce(max(id), 0) from Member").query(Long.class).single();
    }
}
