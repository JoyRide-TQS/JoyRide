package ua.tqs.joyride.service.payment;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * The payment gateway, as the Payments service sees it (SCRUM-62). {@code StripePaymentAdapter} implements it with
 * Stripe (test mode); {@code FakePaymentGatewayAdapter} stands in for Stripe in local runs, tests and E2E. Stripe
 * reports the result of each charge later, through its webhook.
 */
public interface PaymentGatewayPort {

    /**
     * Starts charging this amount, in euros. Asked again with the same idempotency key, it returns the same charge,
     * so a retry never charges twice.
     *
     * @param paymentId our payment, sent along so the webhook can tell which payment Stripe reports on
     */
    GatewayCharge charge(BigDecimal amount, String idempotencyKey, UUID paymentId);

    /** Gives back this amount of a charge; asked again with the same idempotency key, it refunds only once. */
    void refund(String externalId, BigDecimal amount, String idempotencyKey);

    /**
     * Returns when the gateway answers and throws when it does not (SCRUM-46: the admin's system health). Moves no
     * money.
     */
    void checkReachable();

    /**
     * A charge the gateway started.
     *
     * @param externalId the gateway's id for it (Stripe's PaymentIntent id)
     * @param clientSecret what the web UI needs to let the tourist pay it
     */
    record GatewayCharge(String externalId, String clientSecret) {
    }
}
