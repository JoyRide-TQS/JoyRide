package ua.tqs.joyride.config;

import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import ua.tqs.joyride.adapter.payment.FakePaymentGatewayAdapter;
import ua.tqs.joyride.adapter.payment.StripePaymentAdapter;
import ua.tqs.joyride.service.payment.PaymentGatewayPort;

/**
 * Online payments (SCRUM-62). The application has exactly one payment gateway, chosen with
 * {@code joyride.payments.gateway}: {@code fake} ({@link FakePaymentGatewayAdapter}: no request leaves the backend)
 * or {@code stripe} ({@link StripePaymentAdapter}, Stripe test mode). Any other value stops the application from
 * starting, with a message that says so.
 */
@Configuration
@EnableConfigurationProperties(StripeProperties.class)
public class PaymentConfig {

    @Bean
    public PaymentGatewayPort paymentGateway(@Value("${joyride.payments.gateway}") String gateway,
            StripeProperties stripe) {
        return switch (gateway.trim().toLowerCase(Locale.ROOT)) {
            case "fake" -> new FakePaymentGatewayAdapter();
            case "stripe" -> new StripePaymentAdapter(stripe);
            default -> throw new IllegalStateException(
                    "joyride.payments.gateway must be fake or stripe, not \"" + gateway + "\".");
        };
    }
}
