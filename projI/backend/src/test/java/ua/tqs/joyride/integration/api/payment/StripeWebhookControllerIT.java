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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.service.payment.PaymentService;
import ua.tqs.joyride.support.StripeWebhooks;

/**
 * Stripe's webhook, {@code POST /api/v1/payments/webhook} (SCRUM-62), through the real security chain: it needs no
 * access token and no CSRF token, only a valid {@code Stripe-Signature}; it turns PaymentIntent events into calls of
 * the Payments service (mocked here: what those calls do is tested in PaymentServiceTest and the Cucumber scenarios).
 */
@SpringBootTest(properties = "joyride.payments.stripe.webhook-secret=" + StripeWebhookControllerIT.SECRET)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StripeWebhookControllerIT {

    /** Made up for this test; not a Stripe secret. */
    static final String SECRET = "whsec_webhook_it_only";

    private static final String WEBHOOK = "/api/v1/payments/webhook";
    private static final long AMOUNT_CENTS = 3000;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private PaymentService payments;

    // ----- Events that reach the Payments service -----

    /** BR24: no token at all, only Stripe's signature. */
    @Test
    void aSuccessfulPaymentConfirmsIt() throws Exception {
        UUID paymentId = UUID.randomUUID();

        send(StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED, paymentId.toString(), AMOUNT_CENTS))
                .andExpect(status().isOk());

        verify(payments).paymentConfirmed(paymentId);
    }

    @Test
    void aFailedPaymentIsReportedAsFailed() throws Exception {
        UUID paymentId = UUID.randomUUID();

        send(StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_FAILED, paymentId.toString(), AMOUNT_CENTS))
                .andExpect(status().isOk());

        verify(payments).paymentFailed(paymentId);
    }

    // ----- Events that are accepted but ignored (200, so Stripe stops sending them) -----

    @ParameterizedTest
    @ValueSource(strings = {"charge.refunded", "payment_intent.created", "customer.created"})
    void otherEventsAreIgnored(String type) throws Exception {
        send(StripeWebhooks.paymentIntentEvent(type, UUID.randomUUID().toString(), AMOUNT_CENTS))
                .andExpect(status().isOk());

        verifyNoInteractions(payments);
    }

    /** e.g. a payment made in the Stripe dashboard, or by `stripe trigger`: not a JoyRide payment. */
    @Test
    void aPaymentWithoutOurPaymentIdIsIgnored() throws Exception {
        send(StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED, null, AMOUNT_CENTS))
                .andExpect(status().isOk());

        verifyNoInteractions(payments);
    }

    @Test
    void aMalformedPaymentIdIsIgnored() throws Exception {
        send(StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED, "not-a-uuid", AMOUNT_CENTS))
                .andExpect(status().isOk());

        verifyNoInteractions(payments);
    }

    // ----- Calls that cannot be trusted (400) -----

    @Test
    void aCallWithoutSignatureIsRefused() throws Exception {
        String event = succeededEvent();

        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(event))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("The Stripe-Signature header is missing."));

        verifyNoInteractions(payments);
    }

    /** Signed by someone without our secret. */
    @Test
    void aSignatureMadeWithAnotherSecretIsRefused() throws Exception {
        String event = succeededEvent();

        send(event, StripeWebhooks.signature(event, "whsec_someone_else")).andExpect(status().isBadRequest());

        verifyNoInteractions(payments);
    }

    /** A signed event changed on the way (e.g. another payment id): the signature no longer matches. */
    @Test
    void aTamperedEventIsRefused() throws Exception {
        String event = succeededEvent();
        String signature = StripeWebhooks.signature(event, SECRET);
        String tampered = event.replace("\"amount\": 3000", "\"amount\": 1");

        send(tampered, signature).andExpect(status().isBadRequest());

        verifyNoInteractions(payments);
    }

    /** An old event sent again by someone else (a replay): Stripe's signatures are valid for 5 minutes. */
    @Test
    void anOldSignatureIsRefused() throws Exception {
        String event = succeededEvent();
        long tenMinutesAgo = Instant.now().minusSeconds(600).getEpochSecond();

        send(event, StripeWebhooks.signature(event, SECRET, tenMinutesAgo)).andExpect(status().isBadRequest());

        verifyNoInteractions(payments);
    }

    @Test
    void aGarbledSignatureIsRefused() throws Exception {
        send(succeededEvent(), "garbage").andExpect(status().isBadRequest());

        verifyNoInteractions(payments);
    }

    // ----- Only the webhook is open -----

    @Test
    void onlyPostIsOpen() throws Exception {
        mvc.perform(get(WEBHOOK)).andExpect(status().isUnauthorized());
    }

    /** Opening the webhook does not open the rest of the API: a change without a token is still refused. */
    @Test
    void otherPathsStillNeedAToken() throws Exception {
        String bookingPayment = "/api/v1/bookings/" + UUID.randomUUID() + "/payments";

        mvc.perform(post(bookingPayment).contentType(MediaType.APPLICATION_JSON).content("{\"method\": \"CARD\"}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(payments);
    }

    // ----- Helpers -----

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
