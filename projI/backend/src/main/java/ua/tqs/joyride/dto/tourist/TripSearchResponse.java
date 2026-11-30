package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;

/**
 * A trip in the search results (SCRUM-58, AC1): what the tourist needs to choose it.
 *
 * @param departurePoint  name of the hub the trip leaves from
 * @param durationMinutes scheduled duration
 * @param seatsLeft       seats not taken by active bookings; never negative
 * @param full            no seats left, so the trip cannot be booked (AC3)
 */
public record TripSearchResponse(
        UUID id,
        String title,
        String companyName,
        VehicleCategory vehicleType,
        String departurePoint,
        Instant startTime,
        long durationMinutes,
        BigDecimal price,
        int seatsLeft,
        boolean full) {

    public static TripSearchResponse from(Trip trip, int seatsLeft) {
        return new TripSearchResponse(trip.getId(), trip.getTitle(), trip.getCompany().getName(),
                trip.getVehicle().getType().getType(), trip.getHub().getName(), trip.getScheduledStart(),
                trip.scheduledDurationMinutes(), trip.getPrice(), seatsLeft, seatsLeft == 0);
    }
}
