package ua.tqs.joyride.unit.payment;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import ua.tqs.joyride.config.StripeProperties;
import ua.tqs.joyride.controller.payment.StripeWebhookController;
import ua.tqs.joyride.exception.InvalidWebhookException;
import ua.tqs.joyride.service.payment.PaymentService;
import ua.tqs.joyride.support.StripeWebhooks;

/**
 * Without a webhook secret (e.g. STRIPE_WEBHOOK_SECRET forgotten in .env), no event can be trusted: every call is
 * refused, even one that looks signed, instead of failing on an empty key or, worse, accepting anything.
 */
class StripeWebhookControllerTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void withoutAWebhookSecretEveryEventIsRefused(String secret) {
        PaymentService payments = mock(PaymentService.class);
        StripeWebhookController controller = new StripeWebhookController(payments,
                new StripeProperties(null, secret, null, null, null));
        String event = StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED,
                UUID.randomUUID().toString(), 3000);
        byte[] body = event.getBytes(UTF_8);
        String signature = StripeWebhooks.signature(event, "whsec_anything");

        assertThatThrownBy(() -> controller.receive(body, signature))
                .isInstanceOf(InvalidWebhookException.class)
                .hasMessageContaining("no webhook secret");
        verifyNoInteractions(payments);
    }
}
