package ua.tqs.joyride.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Origins (scheme, host and port of the web UI) allowed to call the REST API from a browser.
 * Set with {@code joyride.cors.allowed-origins}, or the {@code JOYRIDE_CORS_ALLOWED_ORIGINS} environment variable.
 */
@ConfigurationProperties(prefix = "joyride.cors")
public record CorsProperties(List<String> allowedOrigins) {

    public CorsProperties {
        allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
    }
}
