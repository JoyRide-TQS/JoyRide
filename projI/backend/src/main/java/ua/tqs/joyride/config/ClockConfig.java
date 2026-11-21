package ua.tqs.joyride.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The platform's notion of "now", in Portuguese time. Services take the clock as a dependency
 * so that date rules (e.g. minimum age, cutoffs) can be tested at their exact boundaries.
 */
@Configuration
public class ClockConfig {

    public static final ZoneId PLATFORM_ZONE = ZoneId.of("Europe/Lisbon");

    @Bean
    Clock clock() {
        return Clock.system(PLATFORM_ZONE);
    }
}
