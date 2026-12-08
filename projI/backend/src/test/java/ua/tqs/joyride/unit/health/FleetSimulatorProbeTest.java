package ua.tqs.joyride.unit.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ua.tqs.joyride.adapter.health.FleetSimulatorProbe;
import ua.tqs.joyride.adapter.telemetry.MqttTelemetryAdapter;
import ua.tqs.joyride.service.health.ComponentDownException;
import ua.tqs.joyride.service.health.SystemComponent;

/** The fleet simulator in the admin's system health (SCRUM-264), seen through the telemetry adapter. */
@ExtendWith(MockitoExtension.class)
class FleetSimulatorProbeTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    @Mock
    private MqttTelemetryAdapter telemetry;

    private FleetSimulatorProbe probe;

    @BeforeEach
    void setUp() {
        probe = new FleetSimulatorProbe(telemetry, Duration.ofMinutes(1), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void itIsTheFleetSimulator() {
        assertThat(probe.component()).isEqualTo(SystemComponent.FLEET_SIMULATOR);
    }

    @Test
    void itIsDownWhenTheBrokerIsUnreachable() {
        when(telemetry.isConnected()).thenReturn(false);

        assertThatThrownBy(probe::probe).isInstanceOf(ComponentDownException.class)
                .hasMessage("Message broker unreachable");
    }

    @Test
    void itIsDownWhenNothingWasEverReceived() {
        when(telemetry.isConnected()).thenReturn(true);
        when(telemetry.lastActivityAt()).thenReturn(Optional.empty());

        assertThatThrownBy(probe::probe).isInstanceOf(ComponentDownException.class)
                .hasMessage("No telemetry received");
    }

    /** Silent for up to 1 minute: exactly 1 minute is still up. */
    @ParameterizedTest(name = "last message {0} ms ago: up")
    @ValueSource(longs = {59_999, 60_000})
    void itIsUpWhenAMessageArrivedWithinTheLimit(long millisAgo) {
        when(telemetry.isConnected()).thenReturn(true);
        when(telemetry.lastActivityAt()).thenReturn(Optional.of(NOW.minusMillis(millisAgo)));

        assertThatCode(probe::probe).doesNotThrowAnyException();
    }

    @Test
    void itIsDownWhenSilentForMoreThanTheLimit() {
        when(telemetry.isConnected()).thenReturn(true);
        when(telemetry.lastActivityAt()).thenReturn(Optional.of(NOW.minusMillis(60_001)));

        assertThatThrownBy(probe::probe).isInstanceOf(ComponentDownException.class)
                .hasMessage("No telemetry received");
    }
}
