package ua.tqs.joyride.integration.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import ua.tqs.joyride.config.LoadTestProfileConfig;

/**
 * A Spring context with the "loadtest" profile does not start together with the deployed platform's profile, even
 * without Flyway (the context below has no Flyway), and starts on its own.
 */
class LoadTestProfileConfigIT {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(LoadTestProfileConfig.class);

    @Test
    void doesNotStartWithTheProdProfile() {
        runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("loadtest", "prod"))
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause()
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("[prod]"));
    }

    @Test
    void startsOnItsOwn() {
        runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("loadtest"))
                .run(context -> assertThat(context).hasNotFailed()
                        .hasSingleBean(FlywayMigrationStrategy.class));
    }
}
