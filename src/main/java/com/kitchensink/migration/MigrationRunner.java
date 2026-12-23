package com.kitchensink.migration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Runs the migration once and stops the application. Exits with an error unless the copy is exact, so
 * a script cannot switch over by mistake. Runs after the collection's indexes and rules are in place.
 */
@Component
@Profile("migration")
class MigrationRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MigrationRunner.class);

    private final MemberMigration migration;
    private final ApplicationContext context;

    MigrationRunner(MemberMigration migration, ApplicationContext context) {
        this.migration = migration;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {
        MigrationReport copied = migration.synchronise();
        log.info("Copy: {}", copied);
        copied.problems().forEach(problem -> log.error("Not copied. {}", problem));

        MigrationReport comparison = migration.compare();
        log.info("Comparison: {}", comparison);
        if (!comparison.isIdentical()) {
            throw new IllegalStateException("The copy does not match the legacy table: " + comparison);
        }
        log.info("Every legacy row matches its copy");
        SpringApplication.exit(context);
    }
}
