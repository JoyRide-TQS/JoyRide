package ua.tqs.joyride.support;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import ua.tqs.joyride.adapter.payment.FakePaymentGatewayAdapter;

/**
 * Test stand-in for Stripe (SCRUM-55, SCRUM-61): the fake gateway (no request leaves the test), which also remembers
 * every refund of a cancelled booking asked for, so a test can check who was refunded and how much. Those refunds are
 * asked with the idempotency key {@code cancel-<booking id>}, which tells the booking. {@link #clear()} forgets them,
 * between tests.
 */
public class RecordingPaymentGateway extends FakePaymentGatewayAdapter {

    private static final String CANCELLATION_KEY = "cancel-";

    /** A refund asked for: the booking and the amount. */
    public record Refund(UUID bookingId, BigDecimal amount) {
    }

    private final List<Refund> refunds = new CopyOnWriteArrayList<>();

    @Override
    public void refund(String externalId, BigDecimal amount, String idempotencyKey) {
        super.refund(externalId, amount, idempotencyKey);
        if (idempotencyKey.startsWith(CANCELLATION_KEY)) {
            refunds.add(new Refund(UUID.fromString(idempotencyKey.substring(CANCELLATION_KEY.length())), amount));
        }
    }

    public List<Refund> refunds() {
        return List.copyOf(refunds);
    }

    public void clear() {
        refunds.clear();
    }
}
