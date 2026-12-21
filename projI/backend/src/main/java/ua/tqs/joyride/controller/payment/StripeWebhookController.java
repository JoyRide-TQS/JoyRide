package ua.tqs.joyride.controller.payment;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.PaymentIntent;
import com.stripe.model.StripeObject;
import com.stripe.net.Webhook;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import ua.tqs.joyride.adapter.payment.StripePaymentAdapter;
import ua.tqs.joyride.config.StripeProperties;
import ua.tqs.joyride.exception.InvalidWebhookException;
import ua.tqs.joyride.service.payment.PaymentService;

/**
 * Stripe's webhook (SCRUM-62): the inbound side of the Stripe adapter. Open without an access token, as Stripe has
 * none: the {@code Stripe-Signature} header, made with the webhook secret, is what proves Stripe sent the event. It
 * turns the events about PaymentIntents into calls of the Payments service; every other event is ignored. A valid
 * event always gets 200, so Stripe stops sending it.
 *
 * <p>{@code joyride.payment.confirmation} times a successful payment from the arrival of its webhook to its
 * confirmation, committed (SLO6: under 3 s in 95% of cases, SCRUM-473).
 */
@RestController
@RequestMapping(StripeWebhookController.PATH)
@Tag(name = "Payments", description = "Online payments of bookings and itineraries")
public class StripeWebhookController {

    public static final String PATH = "/api/v1/payments/webhook";
    public static final String CONFIRMATION_METRIC = "joyride.payment.confirmation";

    static final String PAYMENT_SUCCEEDED = "payment_intent.succeeded";
    static final String PAYMENT_FAILED = "payment_intent.payment_failed";

    private static final Logger LOG = LoggerFactory.getLogger(StripeWebhookController.class);

    private final PaymentService payments;
    private final String webhookSecret;
    private final Timer confirmation;

    public StripeWebhookController(PaymentService payments, StripeProperties properties, MeterRegistry meters) {
        this.payments = payments;
        this.webhookSecret = properties.webhookSecret();
        this.confirmation = Timer.builder(CONFIRMATION_METRIC)
                .description("Time from a successful payment's webhook to its confirmation (SLO6)")
                .publishPercentileHistogram()
                .serviceLevelObjectives(Duration.ofSeconds(3))
                .register(meters);
    }

    @PostMapping
    @Operation(summary = "Stripe's payment events",
            description = "Called by Stripe (or stripe-cli locally), not by the web UI. payment_intent.succeeded "
                    + "confirms the bookings of the payment (BR24), or refunds it if their hold expired (BR15); "
                    + "payment_intent.payment_failed leaves them waiting for payment. A repeated event has no "
                    + "further effect.")
    @ApiResponse(responseCode = "200", description = "Event received")
    @ApiResponse(responseCode = "400", description = "Missing or invalid Stripe-Signature",
            content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<Void> receive(@RequestBody byte[] body,
            @RequestHeader(name = "Stripe-Signature", required = false) String signature) {
        Timer.Sample arrived = Timer.start();
        Event event = verified(new String(body, UTF_8), signature);
        switch (event.getType()) {
            case PAYMENT_SUCCEEDED -> paymentId(event).ifPresent(paymentId -> {
                payments.paymentConfirmed(paymentId);
                arrived.stop(confirmation);
            });
            case PAYMENT_FAILED -> paymentId(event).ifPresent(payments::paymentFailed);
            default -> LOG.debug("Stripe event {} of type {} ignored", event.getId(), event.getType());
        }
        return ResponseEntity.ok().build();
    }

    private Event verified(String payload, String signature) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new InvalidWebhookException("Webhooks are not accepted: no webhook secret is configured.");
        }
        if (signature == null || signature.isBlank()) {
            throw new InvalidWebhookException("The Stripe-Signature header is missing.");
        }
        try {
            return Webhook.constructEvent(payload, signature, webhookSecret);
        } catch (SignatureVerificationException e) {
            throw new InvalidWebhookException("The Stripe-Signature does not match the event.", e);
        }
    }

    /** Our payment's id, from the PaymentIntent's metadata; empty (and logged) when the event has none. */
    private static Optional<UUID> paymentId(Event event) {
        try {
            StripeObject object = event.getDataObjectDeserializer().deserializeUnsafe();
            if (object instanceof PaymentIntent intent && intent.getMetadata() != null) {
                String paymentId = intent.getMetadata().get(StripePaymentAdapter.PAYMENT_ID_METADATA);
                if (paymentId != null) {
                    return Optional.of(UUID.fromString(paymentId));
                }
            }
        } catch (EventDataObjectDeserializationException | IllegalArgumentException e) {
            LOG.warn("Stripe event {} has an unreadable PaymentIntent: {}", event.getId(), e.getMessage());
            return Optional.empty();
        }
        LOG.warn("Stripe event {} is not about a JoyRide payment; ignored", event.getId());
        return Optional.empty();
    }
}
