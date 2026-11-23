package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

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
}
