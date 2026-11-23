package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import ua.tqs.joyride.entity.operator.VehicleCategory;

/**
 * A trip of an itinerary (SCRUM-60).
 *
 * @param price        price per seat
 * @param availability whether it can still be booked (AC10)
 * @param unavailableReason why it cannot be booked, for the tourist; null while it is available
 */
public record ItineraryTripResponse(
        UUID tripId,
        String title,
        String companyName,
        VehicleCategory vehicleType,
        String departurePoint,
        Instant startTime,
        Instant endTime,
        BigDecimal price,
        int seatsLeft,
        TripAvailability availability,
        String unavailableReason) {
}
