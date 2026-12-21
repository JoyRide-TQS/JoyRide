package ua.tqs.joyride.integration.api.payment;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import ua.tqs.joyride.config.SecurityConfig;
import ua.tqs.joyride.config.StripeProperties;
import ua.tqs.joyride.controller.payment.StripeWebhookController;
import ua.tqs.joyride.service.payment.PaymentService;
import ua.tqs.joyride.support.ApiTestConfiguration;
import ua.tqs.joyride.support.StripeWebhooks;

/**
 * Stripe's webhook ({@code POST /api/v1/payments/webhook}, SCRUM-62) through the real security filter chain: no
 * bearer or CSRF token, only a valid {@code Stripe-Signature}. Runs as a lightweight {@code @WebMvcTest} slice
 * without starting PostgreSQL.
 */
@WebMvcTest(StripeWebhookController.class)
@Import({SecurityConfig.class, SimpleMeterRegistry.class})
@EnableConfigurationProperties(StripeProperties.class)
class StripeWebhookControllerIT {

    private static final String SECRET = ApiTestConfiguration.STRIPE_WEBHOOK_SECRET;
    private static final String WEBHOOK = "/api/v1/payments/webhook";
    private static final long AMOUNT_CENTS = 3000;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PaymentService payments;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void dispatchesSucceededAndFailedEventsToPaymentService() throws Exception {
        UUID confirmedId = UUID.randomUUID();
        send(StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED, confirmedId.toString(), AMOUNT_CENTS))
            .andExpect(status().isOk());
        verify(payments).paymentConfirmed(confirmedId);

        UUID failedId = UUID.randomUUID();
        send(StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_FAILED, failedId.toString(), AMOUNT_CENTS))
            .andExpect(status().isOk());
        verify(payments).paymentFailed(failedId);
    }

    @ParameterizedTest
    @ValueSource(strings = {"charge.refunded", "payment_intent.created", "customer.created"})
    void ignoresUnhandledEventsAndEventsWithoutValidPaymentId(String type) throws Exception {
        send(StripeWebhooks.paymentIntentEvent(type, UUID.randomUUID().toString(), AMOUNT_CENTS))
            .andExpect(status().isOk());
        send(StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED, null, AMOUNT_CENTS))
            .andExpect(status().isOk());
        send(StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED, "not-a-uuid", AMOUNT_CENTS))
            .andExpect(status().isOk());

        verifyNoInteractions(payments);
    }

    @Test
    void refusesMissingWrongTamperedExpiredOrGarbledSignatures() throws Exception {
        String event = succeededEvent();

        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(event))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
            .andExpect(jsonPath("$.detail").value("The Stripe-Signature header is missing."));

        send(event, StripeWebhooks.signature(event, "whsec_someone_else")).andExpect(status().isBadRequest());

        String validSig = StripeWebhooks.signature(event, SECRET);
        send(event.replace("\"amount\": 3000", "\"amount\": 1"), validSig).andExpect(status().isBadRequest());

        long tenMinutesAgo = Instant.now().minusSeconds(600).getEpochSecond();
        send(event, StripeWebhooks.signature(event, SECRET, tenMinutesAgo)).andExpect(status().isBadRequest());

        send(event, "garbage").andExpect(status().isBadRequest());

        verifyNoInteractions(payments);
    }

    @Test
    void onlyPostOnWebhookIsOpenWithoutToken() throws Exception {
        mvc.perform(get(WEBHOOK)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/bookings/" + UUID.randomUUID() + "/payments")
                .contentType(MediaType.APPLICATION_JSON).content("{\"method\": \"CARD\"}"))
            .andExpect(status().isUnauthorized());

        verifyNoInteractions(payments);
    }

    private static String succeededEvent() {
        return StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED, UUID.randomUUID().toString(),
            AMOUNT_CENTS);
    }

    private ResultActions send(String event) throws Exception {
        return send(event, StripeWebhooks.signature(event, SECRET));
    }

    private ResultActions send(String event, String signature) throws Exception {
        return mvc.perform(post(WEBHOOK)
            .contentType(MediaType.APPLICATION_JSON)
            .header("Stripe-Signature", signature)
            .content(event));
    }
}
