package ua.tqs.joyride.integration.payment;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;

import ua.tqs.joyride.adapter.payment.StripePaymentAdapter;
import ua.tqs.joyride.config.StripeProperties;
import ua.tqs.joyride.exception.PaymentGatewayException;
import ua.tqs.joyride.service.health.ComponentDownException;
import ua.tqs.joyride.service.health.HealthRules;
import ua.tqs.joyride.service.payment.PaymentGatewayPort.GatewayCharge;

/**
 * The Stripe adapter (SCRUM-62) against WireMock standing in for Stripe's HTTP API: what it sends (amount in cents,
 * euros, our payment id in the metadata, the idempotency key, the test-mode key) and how it handles Stripe's
 * answers: success, a refusal, Stripe busy (retried with the same key) and no answer in time. No request reaches
 * Stripe and no Spring context is started.
 */
class StripePaymentAdapterIT {

    private static final String TEST_KEY = "sk_test_wiremock_only";
    private static final String PAYMENT_INTENTS = "/v1/payment_intents";
    private static final String REFUNDS = "/v1/refunds";
    private static final String BALANCE = "/v1/balance";

    private static final WireMockServer stripe = new WireMockServer(options().dynamicPort());

    private StripePaymentAdapter adapter;

    @BeforeAll
    static void startStripe() {
        stripe.start();
    }

    @AfterAll
    static void stopStripe() {
        stripe.stop();
    }

    @BeforeEach
    void setUp() {
        stripe.resetAll();
        adapter = adapter(TEST_KEY, Duration.ofSeconds(5));
    }

    @Nested
    class Charge {

        @Test
        void createsAPaymentIntentInEurosWithOurPaymentInTheMetadata() {
            UUID paymentId = UUID.randomUUID();
            stripe.stubFor(post(urlEqualTo(PAYMENT_INTENTS))
                    .willReturn(okJson(paymentIntent("pi_123", "pi_123_secret_abc"))));

            GatewayCharge charge = adapter.charge(new BigDecimal("30.00"), "key-1", paymentId);

            assertThat(charge.externalId()).isEqualTo("pi_123");
            assertThat(charge.clientSecret()).isEqualTo("pi_123_secret_abc");
            stripe.verify(1, postRequestedFor(urlEqualTo(PAYMENT_INTENTS))
                    .withHeader("Authorization", equalTo("Bearer " + TEST_KEY))
                    .withHeader("Idempotency-Key", equalTo("key-1"))
                    .withFormParam("amount", equalTo("3000"))
                    .withFormParam("currency", equalTo("eur"))
                    .withFormParam("metadata[paymentId]", equalTo(paymentId.toString()))
                    .withFormParam("automatic_payment_methods[enabled]", equalTo("true")));
        }

        /** Amounts go in cents, never rounded: 0.01 is 1, and 1234.50 is 123450. */
        @ParameterizedTest
        @ValueSource(strings = {"0.01:1", "1234.5:123450", "10:1000"})
        void sendsTheAmountInCents(String amountAndCents) {
            String[] parts = amountAndCents.split(":");
            stripe.stubFor(post(urlEqualTo(PAYMENT_INTENTS)).willReturn(okJson(paymentIntent("pi_1", "s"))));

            adapter.charge(new BigDecimal(parts[0]), "key", UUID.randomUUID());

            stripe.verify(postRequestedFor(urlEqualTo(PAYMENT_INTENTS))
                    .withFormParam("amount", equalTo(parts[1])));
        }

        /** A fraction of a cent is a bug upstream: refused before anything is sent. */
        @Test
        void neverRoundsAFractionOfACent() {
            BigDecimal amount = new BigDecimal("10.005");
            UUID paymentId = UUID.randomUUID();

            assertThatThrownBy(() -> adapter.charge(amount, "key", paymentId))
                    .isInstanceOf(ArithmeticException.class);
            assertThat(stripe.getAllServeEvents()).isEmpty();
        }

        /** Stripe refuses the request (e.g. a card error): nothing charged, the caller gets a gateway error. */
        @Test
        void aRefusalByStripeIsAGatewayError() {
            stripe.stubFor(post(urlEqualTo(PAYMENT_INTENTS)).willReturn(aResponse().withStatus(402)
                    .withHeader("Content-Type", "application/json")
                    .withBody("""
                            {"error": {"type": "card_error", "code": "card_declined",
                                "message": "Your card was declined."}}
                            """)));
            UUID paymentId = UUID.randomUUID();
            BigDecimal amount = new BigDecimal("30.00");

            assertThatThrownBy(() -> adapter.charge(amount, "key", paymentId))
                    .isInstanceOf(PaymentGatewayException.class)
                    .hasMessageContaining(paymentId.toString());
        }

        /** Stripe busy: retried twice, always with the same idempotency key, so it can never charge twice. */
        @Test
        void retriesWithTheSameIdempotencyKeyWhenStripeIsBusy() {
            stripe.stubFor(post(urlEqualTo(PAYMENT_INTENTS)).willReturn(aResponse().withStatus(503)
                    .withHeader("Stripe-Should-Retry", "true")
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"error\": {\"type\": \"api_error\", \"message\": \"Busy\"}}")));
            UUID paymentId = UUID.randomUUID();
            BigDecimal amount = new BigDecimal("30.00");

            assertThatThrownBy(() -> adapter.charge(amount, "key-retry", paymentId))
                    .isInstanceOf(PaymentGatewayException.class);

            List<LoggedRequest> requests = stripe.findAll(postRequestedFor(urlEqualTo(PAYMENT_INTENTS)));
            assertThat(requests).hasSize(3)
                    .allSatisfy(request -> assertThat(request.getHeader("Idempotency-Key")).isEqualTo("key-retry"));
        }

        /** No answer in time: a gateway error, not a request left hanging. */
        @Test
        void noAnswerInTimeIsAGatewayError() {
            StripePaymentAdapter impatient = adapter(TEST_KEY, Duration.ofMillis(200));
            stripe.stubFor(post(urlEqualTo(PAYMENT_INTENTS))
                    .willReturn(okJson(paymentIntent("pi_slow", "s")).withFixedDelay(1_000)));
            UUID paymentId = UUID.randomUUID();
            BigDecimal amount = new BigDecimal("30.00");

            assertThatThrownBy(() -> impatient.charge(amount, "key-slow", paymentId))
                    .isInstanceOf(PaymentGatewayException.class);
            assertThat(stripe.findAll(postRequestedFor(urlEqualTo(PAYMENT_INTENTS))))
                    .allSatisfy(request -> assertThat(request.getHeader("Idempotency-Key")).isEqualTo("key-slow"));
        }
    }

    @Nested
    class Refund {

        @Test
        void refundsTheAmountOfThePaymentIntentWithItsIdempotencyKey() {
            stripe.stubFor(post(urlEqualTo(REFUNDS)).willReturn(okJson("""
                    {"id": "re_1", "object": "refund", "amount": 3000, "currency": "eur",
                        "payment_intent": "pi_123", "status": "succeeded"}
                    """)));

            adapter.refund("pi_123", new BigDecimal("30.00"), "refund-1");

            stripe.verify(1, postRequestedFor(urlEqualTo(REFUNDS))
                    .withHeader("Idempotency-Key", equalTo("refund-1"))
                    .withFormParam("payment_intent", equalTo("pi_123"))
                    .withFormParam("amount", equalTo("3000")));
        }

        @Test
        void aRefusedRefundIsAGatewayError() {
            stripe.stubFor(post(urlEqualTo(REFUNDS)).willReturn(aResponse().withStatus(400)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"error\": {\"type\": \"invalid_request_error\", \"message\": \"No such charge\"}}")));
            BigDecimal amount = new BigDecimal("30.00");

            assertThatThrownBy(() -> adapter.refund("pi_unknown", amount, "refund-2"))
                    .isInstanceOf(PaymentGatewayException.class)
                    .hasMessageContaining("pi_unknown");
        }
    }

    /** SCRUM-46: whether Stripe answers, for the admin's system health. */
    @Nested
    class HealthCheck {

        @Test
        void stripeAnswersWhenItReturnsTheBalance() {
            stripe.stubFor(get(urlEqualTo(BALANCE)).willReturn(okJson("""
                    {"object": "balance", "available": [], "pending": [], "livemode": false}
                    """)));

            adapter.checkReachable();

            stripe.verify(1, getRequestedFor(urlEqualTo(BALANCE))
                    .withHeader("Authorization", equalTo("Bearer " + TEST_KEY)));
        }

        /** Asked once, never retried: the system health wants to know whether Stripe answers now. */
        @Test
        void anErrorIsReportedWithItsHttpStatusOnlyAndNotRetried() {
            stripe.stubFor(get(urlEqualTo(BALANCE)).willReturn(aResponse().withStatus(500)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"error\": {\"type\": \"api_error\", \"message\": \"Something went wrong\"}}")));

            assertThatThrownBy(adapter::checkReachable)
                    .isInstanceOf(ComponentDownException.class)
                    .hasMessage("Answered with HTTP 500");
            stripe.verify(1, getRequestedFor(urlEqualTo(BALANCE)));
        }

        @Test
        void noAnswerIsAGatewayError() {
            StripePaymentAdapter unreachable = new StripePaymentAdapter(new StripeProperties(TEST_KEY, null,
                    "http://localhost:1", Duration.ofSeconds(2), Duration.ofSeconds(2)));

            assertThatThrownBy(unreachable::checkReachable).isInstanceOf(PaymentGatewayException.class)
                    .satisfies(failure -> assertThat(HealthRules.reasonOf(failure)).isEqualTo("Connection refused"));
        }
    }

    @Nested
    class Keys {

        /** JoyRide never moves real money: a live key (or none) stops the application from starting. */
        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"sk_live_123", "rk_live_123", "pk_test_123", "whsec_123"})
        void onlyATestModeSecretKeyIsAccepted(String apiKey) {
            assertThatThrownBy(() -> adapter(apiKey, Duration.ofSeconds(5)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("test-mode");
        }

        @Test
        void aRestrictedTestModeKeyIsAccepted() {
            assertThat(adapter("rk_test_123", Duration.ofSeconds(5))).isNotNull();
        }
    }

    // ----- Helpers -----

    private static StripePaymentAdapter adapter(String apiKey, Duration readTimeout) {
        return new StripePaymentAdapter(new StripeProperties(apiKey, null, stripe.baseUrl(), Duration.ofSeconds(2),
                readTimeout));
    }

    private static String paymentIntent(String id, String clientSecret) {
        return """
                {"id": "%s", "object": "payment_intent", "amount": 3000, "currency": "eur",
                    "client_secret": "%s", "status": "requires_payment_method"}
                """.formatted(id, clientSecret);
    }
}
