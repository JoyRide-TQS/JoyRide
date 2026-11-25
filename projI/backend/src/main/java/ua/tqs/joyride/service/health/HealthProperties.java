package ua.tqs.joyride.service.health;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How the system health is checked (SCRUM-46), from {@code joyride.health.*} in {@code application.properties}.
 *
 * @param checkInterval how often the components are checked (AC4); a status this old or older is checked again
 * @param degradedAfter a component that answers slower than this is DEGRADED (AC3)
 * @param checkTimeout  a component that has not answered after this is DOWN
 * @param historySize   how many checks are kept for the response-time chart (120: an hour at one every 30 seconds)
 */
@ConfigurationProperties(prefix = "joyride.health")
public record HealthProperties(
        Duration checkInterval, Duration degradedAfter, Duration checkTimeout, Integer historySize) {

    public HealthProperties {
        checkInterval = checkInterval == null ? Duration.ofSeconds(30) : checkInterval;
        degradedAfter = degradedAfter == null ? Duration.ofSeconds(2) : degradedAfter;
        checkTimeout = checkTimeout == null ? Duration.ofSeconds(5) : checkTimeout;
        historySize = historySize == null || historySize < 1 ? 120 : historySize;
    }
}
