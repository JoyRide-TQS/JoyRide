package ua.tqs.joyride.integration.health;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.Duration;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.WireMockServer;

import ua.tqs.joyride.adapter.health.KeycloakProbe;
import ua.tqs.joyride.identity.keycloak.KeycloakAdminProperties;
import ua.tqs.joyride.service.health.ComponentDownException;
import ua.tqs.joyride.service.health.HealthProperties;
import ua.tqs.joyride.service.health.HealthRules;

/**
 * The Keycloak probe of the system health (SCRUM-46) against WireMock answering for Keycloak: it asks for the realm,
 * and the reason the admin sees holds only the HTTP status, never what Keycloak said. No Spring context is started.
 */
class KeycloakProbeIT {

    private static final HealthProperties PROPERTIES =
            new HealthProperties(Duration.ofSeconds(30), Duration.ofSeconds(2), Duration.ofSeconds(2), null);

    /** Nothing listens on port 1 */
    private static final String NOBODY = "localhost:1";

    private static final WireMockServer keycloak = new WireMockServer(options().dynamicPort());
    private static final String REALM = "/realms/joyride";

    @BeforeAll
    static void startKeycloak() {
        keycloak.start();
    }

    @AfterAll
    static void stopKeycloak() {
        keycloak.stop();
    }

    @BeforeEach
    void reset() {
        keycloak.resetAll();
    }

    @Test
    void keycloakAnswersWithTheRealm() {
        keycloak.stubFor(get(urlEqualTo(REALM)).willReturn(okJson("{\"realm\": \"joyride\"}")));

        assertThatCode(probe(keycloak.baseUrl())::probe).doesNotThrowAnyException();
        keycloak.verify(1, getRequestedFor(urlEqualTo(REALM)));
    }

    @Test
    void anErrorIsReportedWithItsHttpStatusOnly() {
        keycloak.stubFor(get(urlEqualTo(REALM)).willReturn(aResponse().withStatus(503)
                .withBody("upstream http://keycloak:8080 unavailable")));

        Throwable failure = catchThrowable(probe(keycloak.baseUrl())::probe);

        assertThat(failure).isInstanceOf(ComponentDownException.class);
        assertThat(HealthRules.reasonOf(failure)).isEqualTo("Answered with HTTP 503");
    }

    @Test
    void keycloakThatDoesNotAnswerIsDown() {
        Throwable failure = catchThrowable(probe("http://" + NOBODY)::probe);

        assertThat(HealthRules.reasonOf(failure)).isEqualTo("Connection refused");
    }

    @Test
    void keycloakThatAnswersTooLateIsDown() {
        keycloak.stubFor(get(urlEqualTo(REALM)).willReturn(okJson("{}").withFixedDelay(3_000)));

        Throwable failure = catchThrowable(probe(keycloak.baseUrl())::probe);

        assertThat(HealthRules.reasonOf(failure)).isEqualTo("No answer in time");
    }

    private static KeycloakProbe probe(String baseUrl) {
        return new KeycloakProbe(new KeycloakAdminProperties(baseUrl, "joyride", "joyride-backend", null, null,
                null), PROPERTIES);
    }
}
