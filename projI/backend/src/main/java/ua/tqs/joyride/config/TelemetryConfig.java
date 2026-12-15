package ua.tqs.joyride.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.regex.Pattern;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.micrometer.core.instrument.MeterRegistry;
import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.adapter.health.FleetSimulatorProbe;
import ua.tqs.joyride.adapter.telemetry.CommandReplies;
import ua.tqs.joyride.adapter.telemetry.MqttTelemetryAdapter;
import ua.tqs.joyride.adapter.telemetry.SimulatorMessages;
import ua.tqs.joyride.adapter.telemetry.SimulatorScenarioFile;
import ua.tqs.joyride.service.telemetry.FleetScenarioPort;
import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters;
import ua.tqs.joyride.service.telemetry.TelemetryPort;

/**
 * Fleet telemetry (SCRUM-264). With {@code joyride.telemetry.enabled=true} the backend reads the fleet simulator's
 * messages from the MQTT broker, sends it the vehicles' lock and unlock commands (SCRUM-429), and the admin's system
 * health watches the simulator. With {@code joyride.telemetry.scenario.generated-file} set it also gives the simulator
 * the vehicles JoyRide adds (SCRUM-429, {@link FleetScenarioPort}). Off, none of them exists: the vehicles keep their
 * last telemetry and the trips start and end without commands. A missing broker address, client id or fleet, or a
 * generated scenario without a base that exists, stops the application from starting.
 */
@Configuration
@EnableConfigurationProperties({TelemetryProperties.class, FleetScenarioProperties.class})
@ConditionalOnProperty(prefix = "joyride.telemetry", name = "enabled", havingValue = "true")
public class TelemetryConfig {

    private static final Pattern FLEET_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    @Bean
    public MqttTelemetryAdapter mqttTelemetryAdapter(TelemetryProperties properties, TelemetryPort port,
            TelemetryMessageCounters counters, MeterRegistry meters, Clock clock) {
        require(properties.brokerUrl(), "joyride.telemetry.broker-url");
        require(properties.clientId(), "joyride.telemetry.client-id");
        if (properties.fleetId() == null || !FLEET_ID.matcher(properties.fleetId()).matches()) {
            throw new IllegalStateException("joyride.telemetry.fleet-id must be 1 to 64 letters, digits, - or _.");
        }
        return new MqttTelemetryAdapter(properties,
                new SimulatorMessages(JsonMapper.builder().build(), properties.fleetId()), port, counters,
                new CommandReplies(meters, properties.commandTtl(), clock), clock);
    }

    @Bean
    public FleetSimulatorProbe fleetSimulatorProbe(MqttTelemetryAdapter telemetry, TelemetryProperties properties,
            Clock clock) {
        return new FleetSimulatorProbe(telemetry, properties.silenceAfter(), clock);
    }

    @Bean
    @ConditionalOnProperty(prefix = "joyride.telemetry.scenario", name = "generated-file")
    public FleetScenarioPort simulatorScenarioFile(FleetScenarioProperties properties, Clock clock) {
        require(properties.file(), "joyride.telemetry.scenario.file");
        require(properties.generatedFile(), "joyride.telemetry.scenario.generated-file");
        Path base = Path.of(properties.file());
        if (!Files.isRegularFile(base)) {
            throw new IllegalStateException("joyride.telemetry.scenario.file " + base + " is not a file.");
        }
        return new SimulatorScenarioFile(base, Path.of(properties.generatedFile()), clock);
    }

    private static void require(String value, String property) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(property + " must be set when joyride.telemetry.enabled is true.");
        }
    }
}
