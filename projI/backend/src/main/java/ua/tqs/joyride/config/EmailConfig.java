package ua.tqs.joyride.config;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import ua.tqs.joyride.adapter.email.EmailJsReceiptAdapter;
import ua.tqs.joyride.adapter.email.FakeReceiptEmailAdapter;
import ua.tqs.joyride.identity.AccountDirectory;
import ua.tqs.joyride.service.payment.PaymentReceiptSender;
import ua.tqs.joyride.service.payment.ReceiptEmailPort;

/**
 * Payment receipt emails (SCRUM-279). The application has exactly one email gateway, chosen with
 * {@code joyride.email.gateway}: {@code fake} (nothing is sent) or {@code emailjs}. Any other value stops the
 * application from starting.
 */
@Configuration
@EnableConfigurationProperties(EmailJsProperties.class)
public class EmailConfig {

    /** Receipts waiting to be sent; one more is refused (and logged) rather than using more memory. */
    private static final int QUEUE_SIZE = 200;

    @Bean
    public ReceiptEmailPort receiptEmailGateway(@Value("${joyride.email.gateway}") String gateway,
            EmailJsProperties emailJs) {
        return switch (gateway.trim().toLowerCase(Locale.ROOT)) {
            case "fake" -> new FakeReceiptEmailAdapter();
            case "emailjs" -> new EmailJsReceiptAdapter(emailJs);
            default -> throw new IllegalStateException(
                    "joyride.email.gateway must be fake or emailjs, not \"" + gateway + "\".");
        };
    }

    /** The sender has one background thread of its own, not a shared executor bean. */
    @Bean
    public PaymentReceiptSender paymentReceiptSender(AccountDirectory accounts, ReceiptEmailPort email) {
        ExecutorService oneAtATime = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(QUEUE_SIZE));
        return new PaymentReceiptSender(accounts, email, oneAtATime);
    }
}
