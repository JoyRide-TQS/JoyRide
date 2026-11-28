package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import ua.tqs.joyride.entity.Trip;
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

    /** The vehicle type is null once the trip has lost its vehicle (shown as {@link TripAvailability#NOT_OFFERED}). */
    public static ItineraryTripResponse from(Trip trip, int seatsLeft, TripAvailability availability) {
        VehicleCategory vehicleType = trip.getVehicle() == null ? null : trip.getVehicle().getType().getType();
        return new ItineraryTripResponse(trip.getId(), trip.getTitle(), trip.getCompany().getName(), vehicleType,
                trip.getHub().getName(), trip.getScheduledStart(), trip.getScheduledEnd(), trip.getPrice(), seatsLeft,
                availability, availability.reason());
    }
}
