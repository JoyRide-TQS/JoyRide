package ua.tqs.joyride.support;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.payment.PaymentGateway;

/**
 * Test stand-in for Stripe (SCRUM-55): remembers every refund asked for, so a test can check who was refunded and how
 * much. {@link #clear()} forgets them, between tests.
 */
public class RecordingPaymentGateway implements PaymentGateway {

    /** A refund asked for: the booking and the amount. */
    public record Refund(UUID bookingId, BigDecimal amount) {
    }

    private final List<Refund> refunds = new CopyOnWriteArrayList<>();

    @Override
    public void refund(Booking booking, BigDecimal amount) {
        refunds.add(new Refund(booking.getId(), amount));
    }

    public List<Refund> refunds() {
        return List.copyOf(refunds);
    }

    public void clear() {
        refunds.clear();
    }
}
