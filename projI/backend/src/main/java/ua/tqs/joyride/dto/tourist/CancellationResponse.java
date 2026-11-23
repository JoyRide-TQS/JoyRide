package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.entity.tourist.BookingState;

/**
 * What a cancellation did (SCRUM-61): the bookings it cancelled (one, or those of an itinerary) and what each gives
 * back by BR16.
 *
 * @param totalRefund the sum of the refunds, given back to the card that paid
 */
public record CancellationResponse(List<CancelledBooking> bookings, BigDecimal totalRefund) {

    /**
     * A cancelled booking.
     *
     * @param refundPercent 100, 50 or 0 of what was paid, by the time left before the trip (BR16); 0 when it was
     *                      not paid
     * @param refundAmount  what is given back, rounded down to the cent
     */
    public record CancelledBooking(UUID id, BookingState status, int refundPercent, BigDecimal refundAmount) {
    }
}
