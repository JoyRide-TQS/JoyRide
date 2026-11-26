package ua.tqs.joyride.service.health;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How the system health is checked (SCRUM-46), from {@code joyride.health.*} in {@code application.properties}.
 *
 * @param checkInterval how often the components are checked (AC4); a status this old or older is checked again
 * @param degradedAfter a component that answers slower than this is DEGRADED (AC3)
 * @param checkTimeout  a component that has not answered after this is DOWN
 * @param historyRetention how long checks are kept, in memory, for the response times of the System Health page (7 days,
 *                         the longest window it shows)
 */
@ConfigurationProperties(prefix = "joyride.health")
public record HealthProperties(
        Duration checkInterval, Duration degradedAfter, Duration checkTimeout, Duration historyRetention) {

    public HealthProperties {
        checkInterval = checkInterval == null ? Duration.ofSeconds(30) : checkInterval;
        degradedAfter = degradedAfter == null ? Duration.ofSeconds(2) : degradedAfter;
        checkTimeout = checkTimeout == null ? Duration.ofSeconds(5) : checkTimeout;
        historyRetention = historyRetention == null ? Duration.ofDays(7) : historyRetention;
    }
}
