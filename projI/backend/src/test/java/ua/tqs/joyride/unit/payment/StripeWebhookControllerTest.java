package ua.tqs.joyride.unit.payment;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import ua.tqs.joyride.config.StripeProperties;
import ua.tqs.joyride.controller.payment.StripeWebhookController;
import ua.tqs.joyride.exception.InvalidWebhookException;
import ua.tqs.joyride.service.payment.PaymentService;
import ua.tqs.joyride.support.StripeWebhooks;

class StripeWebhookControllerTest {

    private static final String SECRET = "whsec_synthetic";

    private final PaymentService payments = mock(PaymentService.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    /**
     * Without a webhook secret (e.g. STRIPE_WEBHOOK_SECRET forgotten in .env), no event can be trusted: every call is
     * refused, even one that looks signed, instead of failing on an empty key or, worse, accepting anything.
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void withoutAWebhookSecretEveryEventIsRefused(String secret) {
        StripeWebhookController controller = controllerWith(secret);
        String event = StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED,
                UUID.randomUUID().toString(), 3000);
        byte[] body = event.getBytes(UTF_8);
        String signature = StripeWebhooks.signature(event, "whsec_anything");

        assertThatThrownBy(() -> controller.receive(body, signature))
                .isInstanceOf(InvalidWebhookException.class)
                .hasMessageContaining("no webhook secret");
        verifyNoInteractions(payments);
    }

    /** SLO6: the time from a successful payment's webhook to its confirmation is measured (SCRUM-473). */
    @Test
    void timesTheConfirmationOfASuccessfulPayment() {
        UUID paymentId = UUID.randomUUID();

        receive(StripeWebhooks.PAYMENT_SUCCEEDED, paymentId);

        verify(payments).paymentConfirmed(paymentId);
        assertThat(confirmationTimer().count()).isEqualTo(1);
    }

    /** A failed payment confirms nothing, so it is not part of SLO6. */
    @Test
    void doesNotTimeAFailedPayment() {
        UUID paymentId = UUID.randomUUID();

        receive(StripeWebhooks.PAYMENT_FAILED, paymentId);

        verify(payments).paymentFailed(paymentId);
        assertThat(confirmationTimer().count()).isZero();
    }

    private void receive(String type, UUID paymentId) {
        String event = StripeWebhooks.paymentIntentEvent(type, paymentId.toString(), 3000);
        controllerWith(SECRET).receive(event.getBytes(UTF_8), StripeWebhooks.signature(event, SECRET));
    }

    private Timer confirmationTimer() {
        return meters.get(StripeWebhookController.CONFIRMATION_METRIC).timer();
    }

    private StripeWebhookController controllerWith(String secret) {
        return new StripeWebhookController(payments, new StripeProperties(null, secret, null, null, null), meters);
    }
}
