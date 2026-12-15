package ua.tqs.joyride.simulator.fleet;

import java.time.Instant;

/**
 * A vehicle's telemetry reading, sent on every tick.
 *
 * @param vehicleId the vehicle's code
 * @param at when it was taken
 * @param batteryPercent energy level, 0 to 100
 * @param locked whether it is locked
 * @param position where it is
 * @param hubId the hub it is at; null while it is away from its hub
 * @param speedKmh how fast it moves; 0 when still
 * @param faultCode its current fault; null for none
 */
public record Reading(String vehicleId, Instant at, double batteryPercent, boolean locked, GeoPoint position,
        String hubId, double speedKmh, String faultCode) {
}
