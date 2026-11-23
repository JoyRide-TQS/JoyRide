package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.TripState;

/**
 * A trip of the operator's company, as the operator sees it (SCRUM-54).
 */
public record CompanyTripResponse(
        UUID id,
        String title,
        UUID hubId,
        String hubName,
        @Schema(description = "The stops in order; the first is the departure point, the last the arrival point")
        List<RouteStopDto> route,
        Instant scheduledStart,
        Instant scheduledEnd,
        @Schema(description = "Time between the scheduled start and end")
        long durationMinutes,
        int capacity,
        BigDecimal pricePerSeat,
        TripState state,
        @Schema(description = "Null until a vehicle is assigned")
        UUID vehicleId,
        @Schema(description = "Null until a driver is assigned")
        UUID driverId,
        @Schema(description = "Whether tourists can find and book it: only once it has a vehicle and a driver")
        boolean visibleToTourists) {
}
