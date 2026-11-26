package ua.tqs.joyride.service.health;

import java.time.Instant;

/**
 * What the last check found about one component (SCRUM-46 AC1, AC2).
 *
 * @param reason         why it is not UP, without secrets; null when it is UP
 * @param since          when it got its current status (as far as this backend has seen since it started)
 * @param checkedAt      when it was last checked
 * @param responseTimeMs how long it took to answer, or null when it could not be checked
 */
public record ComponentHealth(
        SystemComponent component, ComponentStatus status, String reason, Instant since, Instant checkedAt,
        Long responseTimeMs) {
}
