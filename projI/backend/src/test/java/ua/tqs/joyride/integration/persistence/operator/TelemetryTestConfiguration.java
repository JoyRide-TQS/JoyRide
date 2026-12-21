package ua.tqs.joyride.integration.persistence.operator;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.mockito.Mockito;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import ua.tqs.joyride.service.telemetry.FleetSyncTrigger;
import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters;
import ua.tqs.joyride.service.telemetry.TelemetryService;
import ua.tqs.joyride.service.telemetry.VehicleCommands;

/**
 * The telemetry service on top of {@code @DataJpaTest} (SCRUM-264), with a fixed clock one second after
 * {@link #READ_AT}. With no vehicle command port, as with the telemetry off, no lock is sent (SCRUM-429). Shared by
 * the telemetry persistence tests, so they share one Spring context.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({TelemetryService.class, TelemetryMessageCounters.class, VehicleCommands.class})
public class TelemetryTestConfiguration {

    public static final Instant READ_AT = Instant.parse("2026-12-05T10:00:00Z");

    @Bean
    Clock clock() {
        return Clock.fixed(READ_AT.plusSeconds(1), ZoneOffset.UTC);
    }

    @Bean
    MeterRegistry meterRegistry() {
        return new SimpleMeterRegistry();
    }

    /** The simulator's fleet sync (SCRUM-432) is not part of these tests: it does nothing. */
    @Bean
    FleetSyncTrigger fleetSyncTrigger() {
        return Mockito.mock(FleetSyncTrigger.class);
    }
}
