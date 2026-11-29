package ua.tqs.joyride.support;

import java.time.Instant;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.admin.AdminRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;

/**
 * Shared test beans for all API {@code @SpringBootTest} classes ({@link ApiIntegrationTest}), so every operator,
 * tourist, notification, security and transaction API test reuses a single Spring context and PostgreSQL container.
 */
@TestConfiguration(proxyBeanMethods = false)
public class ApiTestConfiguration {

    /** Default "now" in every API integration test (reset after each test by {@link ApiTestResetExtension}). */
    public static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");

    /** Matches {@code joyride.payments.stripe.webhook-secret} in {@code src/test/resources/config/application.properties}. */
    public static final String STRIPE_WEBHOOK_SECRET = "whsec_api_it_only";

    @Bean
    @Primary
    MutableClock apiTestClock() {
        return new MutableClock(NOW, ClockConfig.PLATFORM_ZONE);
    }

    @Bean
    IssuedTokens apiIssuedTokens() {
        return new IssuedTokens();
    }

    @Bean
    @Primary
    JwtDecoder apiTestJwtDecoder(IssuedTokens tokens) {
        return tokens::decode;
    }

    @Bean
    @Primary
    RecordingPaymentGateway apiTestPaymentGateway() {
        return new RecordingPaymentGateway();
    }

    @Bean
    @Primary
    InMemoryAccountDirectory apiTestAccountDirectory() {
        return new InMemoryAccountDirectory();
    }

    @Bean
    @Primary
    RecordingReceiptEmail apiTestReceiptEmail() {
        return new RecordingReceiptEmail();
    }

    @Bean
    @SuppressWarnings("java:S107") // wires the shared fixture helper from existing repositories
    ApiFixtures apiFixtures(IssuedTokens tokens, UserRepository users, TouristRepository tourists,
            OperatorRepository operators, AdminRepository admins, CompanyRepository companies, HubRepository hubs,
            VehicleRepository vehicles, DriverRepository drivers, VehicleTypeRepository vehicleTypes,
            TripRepository trips, TripStatusRepository tripStatuses, JdbcTemplate jdbc) {
        return new ApiFixtures(tokens, users, tourists, operators, admins, companies, hubs, vehicles, drivers,
                vehicleTypes, trips, tripStatuses, jdbc);
    }
}
