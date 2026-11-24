package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.tourist.BookingState;

/**
 * One of the tourist's payments and what it pays (SCRUM-62), e.g. for the payment page to know when Stripe's report
 * has confirmed the bookings.
 *
 * @param status PENDING until Stripe reports; SUCCEEDED (bookings confirmed), FAILED (card declined, the tourist can
 *               try again) or REFUNDED (paid after the hold expired, BR15)
 */
public record PaymentDetailsResponse(UUID id, BigDecimal amount, PaymentStatus status, List<PaidBooking> bookings) {

    /**
     * A booking the payment pays.
     *
     * @param code the booking code, given when the payment confirms it; null before
     */
    public record PaidBooking(UUID id, BookingState status, String code, String tripTitle, Instant startTime,
            BigDecimal price) {
    }
}
