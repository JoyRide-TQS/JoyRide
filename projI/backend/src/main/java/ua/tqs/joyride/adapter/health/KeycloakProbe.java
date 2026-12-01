package ua.tqs.joyride.adapter.health;

import java.net.http.HttpClient;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import ua.tqs.joyride.identity.keycloak.KeycloakAdminProperties;
import ua.tqs.joyride.service.health.ComponentDownException;
import ua.tqs.joyride.service.health.ComponentProbe;
import ua.tqs.joyride.service.health.HealthProperties;
import ua.tqs.joyride.service.health.SystemComponent;

/**
 * Whether Keycloak serves the JoyRide realm (SCRUM-46): {@code GET /realms/{realm}}, its public description, which
 * needs no token. Keycloak is reached at {@code joyride.keycloak.admin.base-url}, as the account management does.
 */
@Component
public class KeycloakProbe implements ComponentProbe {

    private final RestClient http;
    private final String realm;

    public KeycloakProbe(KeycloakAdminProperties keycloak, HealthProperties properties) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.checkTimeout()).build());
        requestFactory.setReadTimeout(properties.checkTimeout());
        this.http = RestClient.builder().baseUrl(keycloak.baseUrl()).requestFactory(requestFactory).build();
        this.realm = keycloak.realm();
    }

    @Override
    public SystemComponent component() {
        return SystemComponent.KEYCLOAK;
    }

    @Override
    public void probe() {
        try {
            http.get().uri("/realms/{realm}", realm).retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw new ComponentDownException("Answered with HTTP " + e.getStatusCode().value());
        }
    }
}
