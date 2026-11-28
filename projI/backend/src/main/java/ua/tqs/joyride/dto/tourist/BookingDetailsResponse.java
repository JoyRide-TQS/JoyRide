package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;

/**
 * One of the tourist's bookings with what the web UI shows of its trip, e.g. in the cart (SCRUM-62).
 *
 * @param price       seats times the trip's price per seat
 * @param status      an unpaid booking past its 15 minutes to pay is EXPIRED (BR15)
 * @param expiresAt   end of the 15 minutes to pay an unpaid booking (BR15)
 * @param itineraryId the itinerary it was booked with, paid together with its other bookings (BR25); null for a
 *                    booking of a single trip
 */
public record BookingDetailsResponse(
        UUID id,
        int seats,
        BigDecimal price,
        BookingState status,
        Instant expiresAt,
        UUID itineraryId,
        Trip trip) {

    public static BookingDetailsResponse from(Booking booking, BookingState status) {
        return new BookingDetailsResponse(booking.getId(), booking.getSeats(), booking.getPrice(), status,
                booking.getExpiresAt(), booking.getItinerary() == null ? null : booking.getItinerary().getId(),
                Trip.from(booking.getTrip()));
    }

    /**
     * The booked trip.
     *
     * @param price price per seat
     */
    public record Trip(
            UUID id,
            String title,
            String companyName,
            VehicleCategory vehicleType,
            String departurePoint,
            Instant startTime,
            Instant endTime,
            BigDecimal price) {

        public static Trip from(ua.tqs.joyride.entity.Trip trip) {
            return new Trip(trip.getId(), trip.getTitle(),
                    trip.getCompany() == null ? null : trip.getCompany().getName(),
                    trip.getVehicle() == null ? null : trip.getVehicle().getType().getType(),
                    trip.getHub() == null ? null : trip.getHub().getName(),
                    trip.getScheduledStart(), trip.getScheduledEnd(), trip.getPrice());
        }
    }
}
