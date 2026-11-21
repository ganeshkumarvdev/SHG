package org.shg.bootstrap;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Flyway auto-configuration has completed before this one-shot process exits. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnNotWebApplication
@ConditionalOnProperty(name = "shg.migration.enabled", havingValue = "true")
public class MigrationRunner implements ApplicationRunner {
    private final ConfigurableApplicationContext context;
    public MigrationRunner(ConfigurableApplicationContext context) { this.context = context; }
    @Override public void run(ApplicationArguments arguments) {
        if (!context.getEnvironment().getProperty("spring.flyway.enabled", Boolean.class, true)
                || context.getEnvironment().getProperty("shg.bootstrap.enabled", Boolean.class, false)) {
            throw new IllegalArgumentException("Migration mode requires Flyway and cannot bootstrap accounts");
        }
        context.close();
    }
}
