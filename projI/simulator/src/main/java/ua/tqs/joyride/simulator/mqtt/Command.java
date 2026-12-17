package ua.tqs.joyride.simulator.mqtt;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.simulator.fleet.GeoPoint;

/**
 * A command from the platform.
 *
 * @param vehicleId the vehicle it is for
 * @param name lock, unlock, ping or repair
 * @param commandId echoed in the reply
 * @param expiresAt after this it is rejected with EXPIRED; null if it does not expire
 * @param route for an unlock, the points to ride in order; empty for none
 */
public record Command(String vehicleId, String name, UUID commandId, Instant expiresAt, List<GeoPoint> route) {
}
