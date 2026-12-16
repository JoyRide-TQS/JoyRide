package ua.tqs.joyride.service.operator;

import java.math.BigDecimal;
import java.util.List;

import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.dto.operator.RouteStopDto;

/**
 * The route of a trip as stored in {@code trip.route} (JSONB): {@code {"stops": [{"name", "lat", "lon"}, ...]}}, the
 * stops in order (SCRUM-54).
 */
public final class TripRoute {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private record Stored(List<Stop> stops) {
    }

    private record Stop(String name, BigDecimal lat, BigDecimal lon) {
    }

    private TripRoute() {
    }

    static String toJson(List<RouteStopDto> stops) {
        return JSON.writeValueAsString(new Stored(stops.stream()
                .map(stop -> new Stop(stop.name().strip(), stop.latitude(), stop.longitude()))
                .toList()));
    }

    /** The stops in order; none for a trip stored without a route. */
    public static List<RouteStopDto> fromJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        Stored stored = JSON.readValue(json, Stored.class);
        if (stored.stops() == null) {
            return List.of();
        }
        return stored.stops().stream().map(stop -> new RouteStopDto(stop.name(), stop.lat(), stop.lon())).toList();
    }
}
