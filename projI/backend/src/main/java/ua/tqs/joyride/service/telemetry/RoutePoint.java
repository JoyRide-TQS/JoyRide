package ua.tqs.joyride.service.telemetry;

import java.math.BigDecimal;

/**
 * A point of the route a vehicle rides when its trip starts (SCRUM-432): one of the trip's stops, in WGS84 degrees.
 */
public record RoutePoint(BigDecimal latitude, BigDecimal longitude) {
}
