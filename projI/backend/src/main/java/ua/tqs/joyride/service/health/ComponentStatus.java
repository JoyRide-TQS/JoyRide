package ua.tqs.joyride.service.health;

/**
 * The status of a component (SCRUM-46 AC1), from the best to the worst: the overall status of the platform is the
 * worst of its components' ({@link HealthRules#overall}), so keep this order.
 */
public enum ComponentStatus {
    /** It answered in time */
    UP,
    /** It answered, but slower than {@code joyride.health.degraded-after} (AC3) */
    DEGRADED,
    /** It could not be checked */
    UNKNOWN,
    /** It did not answer, answered with an error, or did not answer within {@code joyride.health.check-timeout} */
    DOWN
}
