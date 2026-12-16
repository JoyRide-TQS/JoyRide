package ua.tqs.joyride.service.telemetry;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.service.operator.TripRoute;

/**
 * A point of the route a vehicle rides when its trip starts (SCRUM-432): one of the trip's stops, in WGS84 degrees.
 */
public record RoutePoint(BigDecimal latitude, BigDecimal longitude) {

    /**
     * The trip's stops, in order, for its vehicle to ride. A stop without coordinates is left out: the simulator would
     * drop a route with one, and the vehicle would not ride at all.
     */
    public static List<RoutePoint> stopsOf(Trip trip) {
        return TripRoute.fromJson(trip.getRoute()).stream()
                .filter(stop -> stop.latitude() != null && stop.longitude() != null)
                .map(stop -> new RoutePoint(stop.latitude(), stop.longitude()))
                .toList();
    }

    public RoutePoint {
        Objects.requireNonNull(latitude, "latitude");
        Objects.requireNonNull(longitude, "longitude");
    }
}
