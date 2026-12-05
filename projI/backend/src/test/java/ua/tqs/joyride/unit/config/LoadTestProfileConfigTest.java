package ua.tqs.joyride.unit.config;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.mock.env.MockEnvironment;

import ua.tqs.joyride.config.LoadTestProfileConfig;

/** The load test data is for the local stack only: never with the deployed platform's or another data profile. */
class LoadTestProfileConfigTest {

    private final LoadTestProfileConfig config = new LoadTestProfileConfig();

    @ParameterizedTest
    @ValueSource(strings = {"prod", "dev", "demo"})
    void refusesToStartWithAnIncompatibleProfile(String other) {
        MockEnvironment environment = withProfiles("loadtest", other);

        assertThatIllegalStateException()
                .isThrownBy(() -> config.loadTestFlywayMigrationStrategy(environment))
                .withMessageContaining("[" + other + "]");
    }

    @Test
    void migratesAsUsualOnItsOwn() {
        Flyway flyway = mock(Flyway.class);

        FlywayMigrationStrategy strategy = config.loadTestFlywayMigrationStrategy(withProfiles("loadtest"));
        strategy.migrate(flyway);

        verify(flyway).migrate();
    }

    private static MockEnvironment withProfiles(String... profiles) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        return environment;
    }
}
