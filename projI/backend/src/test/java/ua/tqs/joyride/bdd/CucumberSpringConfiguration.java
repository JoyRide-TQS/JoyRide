package ua.tqs.joyride.bdd;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.cucumber.spring.CucumberContextConfiguration;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.support.InMemoryAccountDirectory;
import ua.tqs.joyride.support.MutableClock;
import ua.tqs.joyride.support.RecordingPaymentGatewayConfiguration;
import ua.tqs.joyride.support.RecordingVehicleCommands;
import ua.tqs.joyride.support.ScriptedProbes;

/**
 * Spring context shared by all scenarios: the real application on a random port (for REST Assured; MockMvc
 * works too) with PostgreSQL (Testcontainers).
 * Keycloak is not started: {@link IssuedTokens} plays its part, handing out access tokens with the same claims, and
 * {@link InMemoryAccountDirectory} keeps the accounts the admin manages, and {@link ScriptedProbes} stands in for the
 * components whose health the admin monitors (SCRUM-46). {@link RecordingVehicleCommands} keeps the lock and unlock
 * commands that would go to the fleet simulator (SCRUM-429).
 */
@CucumberContextConfiguration
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "joyride.payments.gateway=fake",
    "joyride.payments.stripe.webhook-secret=" + CucumberSpringConfiguration.STRIPE_WEBHOOK_SECRET
})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, CucumberSpringConfiguration.KeycloakStub.class,
    CucumberSpringConfiguration.AdminArea.class, RecordingPaymentGatewayConfiguration.class})
public class CucumberSpringConfiguration {

    /** "Now" in every scenario, unless the scenario says otherwise; tests never depend on the real date. */
    public static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");

    /**
     * Webhook secret of the scenarios, with which they sign the Stripe events they send (SCRUM-62). Made up for the
     * tests: not a Stripe secret, and no request reaches Stripe (the payment gateway is the fake one).
     */
    public static final String STRIPE_WEBHOOK_SECRET = "whsec_cucumber_test_only";

    /** Access tokens "issued by Keycloak" during the scenarios, by token value. */
    public static class IssuedTokens {

        private final Map<String, Jwt> tokens = new ConcurrentHashMap<>();

        public void add(Jwt jwt) {
            tokens.put(jwt.getTokenValue(), jwt);
        }

        Jwt decode(String tokenValue) {
            Jwt jwt = tokens.get(tokenValue);
            if (jwt == null) {
                throw new BadJwtException("Unknown token");
            }
            return jwt;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class KeycloakStub {

        @Bean
        IssuedTokens issuedTokens() {
            return new IssuedTokens();
        }

        /** Replaces the signature check against Keycloak's keys; everything after it is the real chain. */
        @Bean
        JwtDecoder jwtDecoder(IssuedTokens issuedTokens) {
            return issuedTokens::decode;
        }

        /** Keycloak's accounts, for the admin features (SCRUM-48). */
        @Bean
        @Primary
        InMemoryAccountDirectory accountDirectory() {
            return new InMemoryAccountDirectory();
        }

        /** The application's "now": fixed at {@link #NOW}; scenarios can move it ("Given it is ..."). */
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(NOW, ClockConfig.PLATFORM_ZONE);
        }

        /** The components of the system health (SCRUM-46), up or down as the scenario says. */
        @Bean
        static ScriptedProbes scriptedProbes() {
            return new ScriptedProbes();
        }

        /** The fleet simulator's commands (SCRUM-429), recorded instead of sent. */
        @Bean
        RecordingVehicleCommands recordingVehicleCommands() {
            return new RecordingVehicleCommands();
        }
    }

    /**
     * Test-only endpoint reserved to admins, until the real admin endpoints exist. Nested in a
     * {@code @TestConfiguration}, so the component scan of other test contexts never picks it up.
     */
    @TestConfiguration(proxyBeanMethods = false)
    @Import(AdminArea.AdminAreaController.class)
    static class AdminArea {

        @RestController
        static class AdminAreaController {

            @GetMapping("/api/v1/test-admin-area")
            @PreAuthorize("hasRole('ADMIN')")
            String adminArea() {
                return "ok";
            }
        }
    }
}
