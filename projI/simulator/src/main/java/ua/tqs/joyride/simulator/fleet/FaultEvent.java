package ua.tqs.joyride.simulator.fleet;

import java.time.Instant;

/**
 * A fault that appeared ({@code FAULT_RAISED}) or went away ({@code FAULT_CLEARED}).
 *
 * @param vehicleId the vehicle's code
 * @param at when
 * @param raised true when it appeared, false when it went away
 * @param code the fault's code
 * @param severity the fault's severity
 */
public record FaultEvent(String vehicleId, Instant at, boolean raised, String code, String severity) {
}
