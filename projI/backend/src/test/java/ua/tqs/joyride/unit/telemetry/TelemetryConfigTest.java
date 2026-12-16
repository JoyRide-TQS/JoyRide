package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import ua.tqs.joyride.adapter.telemetry.MqttTelemetryAdapter;
import ua.tqs.joyride.config.FleetScenarioProperties;
import ua.tqs.joyride.config.TelemetryConfig;
import ua.tqs.joyride.config.TelemetryProperties;
import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters;
import ua.tqs.joyride.service.telemetry.TelemetryPort;

/** SCRUM-264: with the telemetry on, a missing or bad broker setting stops the application from starting. */
class TelemetryConfigTest {

    private final TelemetryConfig config = new TelemetryConfig();
    private final TelemetryPort port = mock(TelemetryPort.class);

    @Test
    void aCompleteSettingMakesTheAdapter() {
        assertThat(adapter(properties("tcp://rabbitmq:1883", "joyride-backend", "joyride"))).isNotNull();
    }

    @Test
    void unsetIntervalsHaveTheirDefaults() {
        TelemetryProperties properties = properties("tcp://rabbitmq:1883", "joyride-backend", "joyride");

        assertThat(properties.reconnectInterval()).isEqualTo(Duration.ofSeconds(5));
        assertThat(properties.silenceAfter()).isEqualTo(Duration.ofMinutes(1));
        assertThat(properties.commandTtl()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void thePasswordIsNeverPrinted() {
        TelemetryProperties properties = new TelemetryProperties(true, "tcp://rabbitmq:1883", "joyride",
                "test-only-secret", "joyride-backend", "joyride", null, null, null);

        assertThat(properties.toString()).doesNotContain("test-only-secret");
    }

    @ParameterizedTest(name = "broker \"{0}\"")
    @NullSource
    @ValueSource(strings = {" "})
    void aMissingBrokerStopsTheApplication(String broker) {
        TelemetryProperties properties = properties(broker, "joyride-backend", "joyride");

        assertThatThrownBy(() -> adapter(properties)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("joyride.telemetry.broker-url");
    }

    @Test
    void aMissingClientIdStopsTheApplication() {
        TelemetryProperties properties = properties("tcp://rabbitmq:1883", "", "joyride");

        assertThatThrownBy(() -> adapter(properties)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("joyride.telemetry.client-id");
    }

    /** The contract's identifiers: 1 to 64 letters, digits, - or _; never a topic wildcard or level. */
    @ParameterizedTest(name = "fleet \"{0}\"")
    @NullSource
    @ValueSource(strings = {"", "fleet/01", "fleet+", "#",
        "a234567890123456789012345678901234567890123456789012345678901234x"})
    void aFleetThatIsNotAnIdentifierStopsTheApplication(String fleet) {
        TelemetryProperties properties = properties("tcp://rabbitmq:1883", "joyride-backend", fleet);

        assertThatThrownBy(() -> adapter(properties)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("joyride.telemetry.fleet-id");
    }

    @Test
    void aFleetOf64CharactersIsAccepted() {
        String fleet = "f".repeat(64);

        assertThat(adapter(properties("tcp://rabbitmq:1883", "joyride-backend", fleet))).isNotNull();
    }

    /** SCRUM-429: the scenario the backend generates for the simulator starts from the committed one. */
    @Test
    void aGeneratedScenarioStartsFromTheCommittedOne(@TempDir Path folder) throws IOException {
        Path base = Files.writeString(folder.resolve("scenario.yml"), "fleetId: joyride");
        FleetScenarioProperties properties = new FleetScenarioProperties(base.toString(),
                folder.resolve("generated.yml").toString(), null);

        assertThat(config.simulatorScenarioFile(properties, Clock.systemUTC()).vehicleCodes()).isEmpty();
        assertThat(properties.syncInterval()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void aGeneratedScenarioWithoutTheCommittedOneStopsTheApplication(@TempDir Path folder) {
        FleetScenarioProperties properties = new FleetScenarioProperties(folder.resolve("missing.yml").toString(),
                folder.resolve("generated.yml").toString(), null);

        assertThatThrownBy(() -> config.simulatorScenarioFile(properties, Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("joyride.telemetry.scenario.file");
    }

    @ParameterizedTest(name = "committed scenario \"{0}\"")
    @NullSource
    @ValueSource(strings = {" "})
    void aGeneratedScenarioWithNoCommittedOneSetStopsTheApplication(String file, @TempDir Path folder) {
        FleetScenarioProperties properties = new FleetScenarioProperties(file,
                folder.resolve("generated.yml").toString(), null);

        assertThatThrownBy(() -> config.simulatorScenarioFile(properties, Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("joyride.telemetry.scenario.file");
    }

    private MqttTelemetryAdapter adapter(TelemetryProperties properties) {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        return config.mqttTelemetryAdapter(properties, port, new TelemetryMessageCounters(meters), meters,
                Clock.systemUTC());
    }

    private static TelemetryProperties properties(String broker, String clientId, String fleet) {
        return new TelemetryProperties(true, broker, null, null, clientId, fleet, null, null, null);
    }
}
