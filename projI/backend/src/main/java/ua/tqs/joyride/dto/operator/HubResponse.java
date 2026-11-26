package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Hub;

/**
 * A hub of the operator's company, as returned by the API.
 */
public record HubResponse(
        UUID id,
        String name,
        String address,
        BigDecimal latitude,
        BigDecimal longitude,
        Integer maxVehicles,
        @Schema(type = "string", pattern = "HH:mm", example = "09:00")
        @JsonFormat(pattern = "HH:mm") LocalTime openingHours,
        @Schema(type = "string", pattern = "HH:mm", example = "19:00")
        @JsonFormat(pattern = "HH:mm") LocalTime closingHours,
        @Schema(description = "Answering a change of the hub only: its scheduled trips that are now outside its opening "
                + "hours (SCRUM-70 AC13). They stay scheduled; the operator decides what to do with them. Empty "
                + "otherwise")
        List<TripOutsideHours> scheduledTripsOutsideHours) {

    /** A scheduled trip outside the hub's new opening hours. */
    public record TripOutsideHours(UUID id, String title, Instant scheduledStart, Instant scheduledEnd) {

        public static TripOutsideHours from(Trip trip) {
            return new TripOutsideHours(trip.getId(), trip.getTitle(), trip.getScheduledStart(),
                    trip.getScheduledEnd());
        }
    }

    public static HubResponse from(Hub hub) {
        return from(hub, List.of());
    }

    public static HubResponse from(Hub hub, List<TripOutsideHours> scheduledTripsOutsideHours) {
        return new HubResponse(hub.getId(), hub.getName(), hub.getAddress(), hub.getLatitude(),
                hub.getLongitude(), hub.getMaxVehicles(), hub.getOpeningHours(), hub.getClosingHours(),
                scheduledTripsOutsideHours);
    }
}
