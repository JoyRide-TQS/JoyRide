package ua.tqs.joyride.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Stripe (test mode) settings (SCRUM-62), under {@code joyride.payments.stripe}. The keys come from the environment
 * ({@code STRIPE_SECRET_KEY}, {@code STRIPE_WEBHOOK_SECRET}); they are never committed.
 *
 * @param apiKey secret API key ({@code sk_test_...}); only needed when {@code joyride.payments.gateway=stripe}
 * @param webhookSecret signing secret of the webhook ({@code whsec_...}, given by {@code stripe listen})
 * @param apiBase Stripe's API address; tests point it to WireMock
 */
@ConfigurationProperties(prefix = "joyride.payments.stripe")
public record StripeProperties(String apiKey, String webhookSecret, String apiBase) {
}
