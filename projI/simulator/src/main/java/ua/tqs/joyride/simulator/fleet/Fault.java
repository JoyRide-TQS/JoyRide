package ua.tqs.joyride.simulator.fleet;

import java.time.Instant;

/**
 * A vehicle's current fault.
 *
 * @param code UPPER_SNAKE_CASE, e.g. FLAT_TIRE
 * @param severity INFO, WARNING or CRITICAL
 * @param since when it appeared
 * @param clearsAt when it goes away by itself
 */
public record Fault(String code, String severity, Instant since, Instant clearsAt) {
}
