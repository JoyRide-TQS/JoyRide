package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;

/**
 * A tourist's booking (SCRUM-59).
 *
 * @param price     seats times the trip's price per seat
 * @param expiresAt end of the 15 minutes to pay an unpaid booking (BR15)
 */
public record BookingResponse(
        UUID id,
        UUID tripId,
        int seats,
        BigDecimal price,
        BookingState status,
        Instant expiresAt) {

    public static BookingResponse from(Booking booking) {
        return new BookingResponse(booking.getId(), booking.getTrip().getId(), booking.getSeats(), booking.getPrice(),
                booking.getStatus().getStatus(), booking.getExpiresAt());
    }
}
