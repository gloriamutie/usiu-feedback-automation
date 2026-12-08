package com.usiu.feedback.response.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;
import com.usiu.feedback.response.service.LegacyResponseMigration;

@Component
@ConditionalOnProperty(name = "feedback.migrate-legacy-responses", havingValue = "true")
public class LegacyMigrationRunner implements ApplicationRunner {
    private final LegacyResponseMigration migration;
    private final ConfigurableApplicationContext context;
    private final boolean apply;

    public LegacyMigrationRunner(LegacyResponseMigration migration, ConfigurableApplicationContext context,
            @Value("${feedback.legacy-migration-apply:false}") boolean apply) {
        this.migration = migration;
        this.context = context;
        this.apply = apply;
    }

    @Override public void run(ApplicationArguments args) {
        long count = migration.migrate(apply);
        System.out.println((apply ? "Migrated legacy responses: " : "Legacy responses requiring migration: ") + count);
        context.close();
    }
}
