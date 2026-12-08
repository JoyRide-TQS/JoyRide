package ua.tqs.joyride.config;

import java.util.List;
import java.util.Set;

import org.flywaydb.core.Flyway;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

/**
 * The "loadtest" profile (application-loadtest.properties) loads the synthetic data of the k6 load tests. It is for the
 * local Docker Compose stack only: the backend refuses to start when it is active together with the profile of the
 * deployed platform (prod) or another data profile (dev, demo). The check runs when this configuration is created,
 * with or without Flyway; with Flyway, before it writes anything to the database, as its migration strategy below
 * needs this configuration first.
 */
@Configuration
@Profile(LoadTestProfileConfig.PROFILE)
public class LoadTestProfileConfig {

    public static final String PROFILE = "loadtest";

    /** Profiles that never run with "loadtest": the deployed platform's and the other data sets. */
    private static final Set<String> INCOMPATIBLE_PROFILES = Set.of("prod", "dev", "demo");

    public LoadTestProfileConfig(Environment environment) {
        checkProfiles(environment.getActiveProfiles());
    }

    /** Flyway's migration at startup, as usual; declared here so that the check above always runs first. */
    @Bean
    public FlywayMigrationStrategy loadTestFlywayMigrationStrategy() {
        return Flyway::migrate;
    }

    /** Throws when an incompatible profile is active with "loadtest". */
    public static void checkProfiles(String... activeProfiles) {
        List<String> incompatible = List.of(activeProfiles).stream()
                .filter(INCOMPATIBLE_PROFILES::contains)
                .sorted()
                .toList();
        if (!incompatible.isEmpty()) {
            throw new IllegalStateException("The \"" + PROFILE + "\" profile (load test data) is for the local stack "
                    + "only and cannot run with " + incompatible + ": remove it from SPRING_PROFILES_ACTIVE.");
        }
    }
}
