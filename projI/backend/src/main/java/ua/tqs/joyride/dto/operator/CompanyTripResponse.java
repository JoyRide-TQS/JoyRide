package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;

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
        @Schema(description = "When the trip actually started; null until it starts (SCRUM-57)")
        Instant actualStart,
        @Schema(description = "When the trip actually ended; null until it ends (SCRUM-57)")
        Instant actualEnd,
        @Schema(description = "Null until a vehicle is assigned")
        UUID vehicleId,
        @Schema(description = "The assigned vehicle's code; null until a vehicle is assigned (SCRUM-56)")
        String vehicleCode,
        @Schema(description = "Null until a driver is assigned")
        UUID driverId,
        @Schema(description = "The assigned driver's first and last name; null until a driver is assigned (SCRUM-56)")
        String driverName,
        @Schema(description = "Whether tourists can find and book it: only once it has a vehicle and a driver")
        boolean visibleToTourists) {

    public static CompanyTripResponse from(Trip trip, List<RouteStopDto> route, boolean visibleToTourists) {
        Hub hub = trip.getHub();
        Vehicle vehicle = trip.getVehicle();
        Driver driver = trip.getDriver();
        return new CompanyTripResponse(trip.getId(), trip.getTitle(), hub.getId(), hub.getName(), route,
                trip.getScheduledStart(), trip.getScheduledEnd(), trip.scheduledDurationMinutes(), trip.getCapacity(),
                trip.getPrice(), trip.getStatus().getStatus(), trip.getActualStart(), trip.getActualEnd(),
                vehicle == null ? null : vehicle.getId(), vehicle == null ? null : vehicle.getCode(),
                driver == null ? null : driver.getId(), driver == null ? null : driver.fullName(),
                visibleToTourists);
    }
}
