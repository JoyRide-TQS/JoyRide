package ua.tqs.joyride.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Online payments (SCRUM-62). The payment gateway is chosen with {@code joyride.payments.gateway}: {@code fake}
 * ({@code FakePaymentGatewayAdapter}: no request leaves the backend) or {@code stripe} ({@code StripePaymentAdapter},
 * Stripe test mode).
 */
@Configuration
@EnableConfigurationProperties(StripeProperties.class)
public class PaymentConfig {
}
