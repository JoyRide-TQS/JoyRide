package ua.tqs.joyride.support;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Stripe's webhook events, as tests send them (SCRUM-62): a PaymentIntent event and its {@code Stripe-Signature}.
 * Synthetic: no Stripe account or secret is involved.
 */
public final class StripeWebhooks {

    public static final String PAYMENT_SUCCEEDED = "payment_intent.succeeded";
    public static final String PAYMENT_FAILED = "payment_intent.payment_failed";

    private StripeWebhooks() {
    }

    /**
     * An event about a PaymentIntent, with a new event id. {@code paymentId} goes in the PaymentIntent's
     * {@code metadata.paymentId} as given (any text, to test bad values); {@code null} leaves the metadata empty.
     * Amounts are in cents, as Stripe sends them.
     */
    public static String paymentIntentEvent(String type, String paymentId, long amountCents) {
        String metadata = paymentId == null ? "{}" : "{\"paymentId\": \"%s\"}".formatted(paymentId);
        String intentStatus = PAYMENT_SUCCEEDED.equals(type) ? "succeeded" : "requires_payment_method";
        return """
                {
                    "id": "evt_test_%s",
                    "object": "event",
                    "type": "%s",
                    "livemode": false,
                    "created": %d,
                    "data": {
                        "object": {
                            "id": "pi_test_%s",
                            "object": "payment_intent",
                            "amount": %d,
                            "currency": "eur",
                            "status": "%s",
                            "metadata": %s
                        }
                    }
                }
                """.formatted(compactUuid(), type, Instant.now().getEpochSecond(), compactUuid(), amountCents,
                intentStatus, metadata);
    }

    /** Stripe's signature of the payload, made now (the Stripe SDK refuses ones more than 5 minutes from now). */
    public static String signature(String payload, String secret) {
        return signature(payload, secret, Instant.now().getEpochSecond());
    }

    /** {@code t=<timestamp>,v1=<HMAC-SHA256 of "<timestamp>.<payload>" with the secret>}. */
    public static String signature(String payload, String secret, long timestamp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(UTF_8), "HmacSHA256"));
            byte[] signed = mac.doFinal((timestamp + "." + payload).getBytes(UTF_8));
            return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(signed);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String compactUuid() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
