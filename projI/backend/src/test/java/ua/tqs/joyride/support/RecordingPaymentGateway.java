package ua.tqs.joyride.support;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import ua.tqs.joyride.adapter.payment.FakePaymentGatewayAdapter;

/**
 * Test stand-in for Stripe (SCRUM-55, SCRUM-61, SCRUM-62): the fake gateway (no request leaves the test), which also
 * records every refund requested and can simulate a one-off charge or refund failure without needing a Mockito spy
 * (so tests keep sharing the same Spring context). {@link #clear()} resets both recorded calls and scripted failures.
 */
public class RecordingPaymentGateway extends FakePaymentGatewayAdapter {

    private static final String CANCELLATION_KEY = "cancel-";

    /** A cancellation refund asked for: the booking and the amount. */
    public record Refund(UUID bookingId, BigDecimal amount) {
    }

    /** Any refund asked for, with its gateway reference, amount and idempotency key. */
    public record RefundCall(String externalId, BigDecimal amount, String idempotencyKey) {
    }

    private final List<Refund> refunds = new CopyOnWriteArrayList<>();
    private final List<RefundCall> allRefunds = new CopyOnWriteArrayList<>();
    private final AtomicReference<RuntimeException> nextChargeFailure = new AtomicReference<>();
    private final AtomicReference<RuntimeException> nextRefundFailure = new AtomicReference<>();

    @Override
    public GatewayCharge charge(BigDecimal amount, String reference, UUID paymentId) {
        RuntimeException failure = nextChargeFailure.getAndSet(null);
        if (failure != null) {
            throw failure;
        }
        return super.charge(amount, reference, paymentId);
    }

    @Override
    public void refund(String externalId, BigDecimal amount, String idempotencyKey) {
        allRefunds.add(new RefundCall(externalId, amount, idempotencyKey));
        RuntimeException failure = nextRefundFailure.getAndSet(null);
        if (failure != null) {
            throw failure;
        }
        super.refund(externalId, amount, idempotencyKey);
        if (idempotencyKey != null && idempotencyKey.startsWith(CANCELLATION_KEY)) {
            refunds.add(new Refund(UUID.fromString(idempotencyKey.substring(CANCELLATION_KEY.length())), amount));
        }
    }

    public void failNextCharge(RuntimeException failure) {
        nextChargeFailure.set(failure);
    }

    public void failNextRefund(RuntimeException failure) {
        nextRefundFailure.set(failure);
    }

    public List<Refund> refunds() {
        return List.copyOf(refunds);
    }

    public List<RefundCall> allRefunds() {
        return List.copyOf(allRefunds);
    }

    public void clear() {
        refunds.clear();
        allRefunds.clear();
        nextChargeFailure.set(null);
        nextRefundFailure.set(null);
    }
}
