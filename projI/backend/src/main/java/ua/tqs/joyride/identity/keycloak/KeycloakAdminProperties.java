package ua.tqs.joyride.identity.keycloak;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How the backend reaches Keycloak's admin REST API to manage accounts (SCRUM-48). It logs in as the service account
 * of the {@code joyride-backend} client (client credentials grant), whose secret comes from the environment
 * ({@code JOYRIDE_BACKEND_CLIENT_SECRET}), never from the repository.
 *
 * @param baseUrl        Keycloak's URL as seen from the backend, e.g. {@code http://keycloak:8080} in Docker Compose
 * @param realm          realm of the JoyRide accounts
 * @param clientId       confidential client whose service account may manage users
 * @param clientSecret   secret of that client; without it the admin features answer 502
 * @param connectTimeout how long to wait to connect to Keycloak
 * @param readTimeout    how long to wait for Keycloak's answer
 */
@ConfigurationProperties(prefix = "joyride.keycloak.admin")
public record KeycloakAdminProperties(
        String baseUrl, String realm, String clientId, String clientSecret, Duration connectTimeout,
        Duration readTimeout) {

    public KeycloakAdminProperties {
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(5) : connectTimeout;
        readTimeout = readTimeout == null ? Duration.ofSeconds(10) : readTimeout;
    }

    public boolean hasClientSecret() {
        return clientSecret != null && !clientSecret.isBlank();
    }

    /** Never shows the client secret, so it cannot end up in a log. */
    @Override
    public String toString() {
        return "KeycloakAdminProperties[baseUrl=" + baseUrl + ", realm=" + realm + ", clientId=" + clientId
            + ", clientSecret=****, connectTimeout=" + connectTimeout + ", readTimeout=" + readTimeout + "]";
    }
}
