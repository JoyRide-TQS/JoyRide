package ua.tqs.joyride.adapter.payment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;

import ua.tqs.joyride.config.StripeProperties;
import ua.tqs.joyride.exception.PaymentGatewayException;
import ua.tqs.joyride.service.payment.PaymentGatewayPort;

/**
 * The payment gateway with Stripe, in test mode ({@code joyride.payments.gateway=stripe}): charges are
 * PaymentIntents, in euros, carrying our payment's id in {@code metadata.paymentId} so the webhook can tell which
 * payment Stripe reports on. Every request sends an idempotency key, so a retry never charges or refunds twice.
 * <p>
 * Only test-mode keys are accepted: JoyRide never moves real money.
 */
@Component
@ConditionalOnProperty(name = "joyride.payments.gateway", havingValue = "stripe")
public class StripePaymentAdapter implements PaymentGatewayPort {

    /** Metadata key of the PaymentIntent with our payment's id; read back by the webhook. */
    public static final String PAYMENT_ID_METADATA = "paymentId";

    private static final String CURRENCY = "eur";
    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 10_000;
    private static final int NETWORK_RETRIES = 2;

    private final StripeClient stripe;

    public StripePaymentAdapter(StripeProperties properties) {
        String apiKey = properties.apiKey();
        if (apiKey == null || !(apiKey.startsWith("sk_test_") || apiKey.startsWith("rk_test_"))) {
            throw new IllegalStateException("joyride.payments.gateway=stripe needs a Stripe test-mode secret key "
                    + "(sk_test_...) in STRIPE_SECRET_KEY; live keys are refused.");
        }
        StripeClient.StripeClientBuilder builder = StripeClient.builder()
                .setApiKey(apiKey)
                .setConnectTimeout(CONNECT_TIMEOUT_MS)
                .setReadTimeout(READ_TIMEOUT_MS)
                .setMaxNetworkRetries(NETWORK_RETRIES);
        if (properties.apiBase() != null && !properties.apiBase().isBlank()) {
            builder.setApiBase(properties.apiBase());
        }
        this.stripe = builder.build();
    }

    @Override
    public GatewayCharge charge(BigDecimal amount, String idempotencyKey, UUID paymentId) {
        PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                .setAmount(cents(amount))
                .setCurrency(CURRENCY)
                .putMetadata(PAYMENT_ID_METADATA, paymentId.toString())
                .setAutomaticPaymentMethods(PaymentIntentCreateParams.AutomaticPaymentMethods.builder()
                        .setEnabled(true)
                        .build())
                .build();
        try {
            PaymentIntent intent = stripe.v1().paymentIntents().create(params, withKey(idempotencyKey));
            return new GatewayCharge(intent.getId(), intent.getClientSecret());
        } catch (StripeException e) {
            throw new PaymentGatewayException("Stripe did not create the payment " + paymentId, e);
        }
    }

    @Override
    public void refund(String externalId, BigDecimal amount, String idempotencyKey) {
        RefundCreateParams params = RefundCreateParams.builder()
                .setPaymentIntent(externalId)
                .setAmount(cents(amount))
                .build();
        try {
            stripe.v1().refunds().create(params, withKey(idempotencyKey));
        } catch (StripeException e) {
            throw new PaymentGatewayException("Stripe did not refund the payment " + externalId, e);
        }
    }

    /** Stripe's amounts are in cents; a euro amount with more than two decimals is an error, never rounded. */
    static long cents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
    }

    private static RequestOptions withKey(String idempotencyKey) {
        return RequestOptions.builder().setIdempotencyKey(idempotencyKey).build();
    }
}
