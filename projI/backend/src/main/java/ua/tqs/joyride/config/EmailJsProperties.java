package ua.tqs.joyride.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * EmailJS settings (SCRUM-279), under {@code joyride.email.emailjs}. The ids and keys come from the environment
 * ({@code EMAILJS_*}); they are never committed.
 *
 * @param serviceId id of the email service connected in EmailJS
 * @param templateId id of the receipt template
 * @param publicKey the account's public key
 * @param privateKey the account's private key
 * @param apiBase EmailJS's API address; tests point it to WireMock
 * @param connectTimeout how long to wait for the connection (default 5 s)
 * @param readTimeout how long to wait for the answer (default 10 s)
 * @param minInterval time between two requests: EmailJS accepts one per second (default 1 s)
 */
@ConfigurationProperties(prefix = "joyride.email.emailjs")
public record EmailJsProperties(String serviceId, String templateId, String publicKey, String privateKey,
        String apiBase, Duration connectTimeout, Duration readTimeout, Duration minInterval) {

    public EmailJsProperties {
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(5) : connectTimeout;
        readTimeout = readTimeout == null ? Duration.ofSeconds(10) : readTimeout;
        minInterval = minInterval == null ? Duration.ofSeconds(1) : minInterval;
    }

    /** Never prints the keys. */
    @Override
    public String toString() {
        return "EmailJsProperties[serviceId=" + serviceId + ", templateId=" + templateId + ", apiBase=" + apiBase + "]";
    }
}
