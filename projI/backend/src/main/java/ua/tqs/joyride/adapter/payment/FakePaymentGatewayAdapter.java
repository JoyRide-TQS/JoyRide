package ua.tqs.joyride.adapter.payment;

import java.math.BigDecimal;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import ua.tqs.joyride.service.payment.PaymentGatewayPort;

/**
 * Stands in for Stripe in local runs, tests and E2E ({@code joyride.payments.gateway=fake}): no request leaves the
 * backend and no money moves. A charge is known by an id made from the payment's, so asking again for the same
 * payment gives the same charge, as Stripe does with the idempotency key. The result of a payment arrives, as with
 * Stripe, through the webhook (tests send it themselves, signed with the webhook secret).
 */
@Component
@ConditionalOnProperty(name = "joyride.payments.gateway", havingValue = "fake")
public class FakePaymentGatewayAdapter implements PaymentGatewayPort {

    private static final Logger LOG = LoggerFactory.getLogger(FakePaymentGatewayAdapter.class);

    /** The id of the fake charge of a payment, as {@code pi_fake_<payment id without dashes>}. */
    public static String chargeIdOf(UUID paymentId) {
        return "pi_fake_" + paymentId.toString().replace("-", "");
    }

    @Override
    public GatewayCharge charge(BigDecimal amount, String idempotencyKey, UUID paymentId) {
        String chargeId = chargeIdOf(paymentId);
        LOG.info("Fake payment gateway: charge {} of {} EUR for payment {}", chargeId, amount, paymentId);
        return new GatewayCharge(chargeId, chargeId + "_secret_fake");
    }

    @Override
    public void refund(String externalId, BigDecimal amount, String idempotencyKey) {
        LOG.info("Fake payment gateway: refund of {} EUR of charge {}", amount, externalId);
    }
}
