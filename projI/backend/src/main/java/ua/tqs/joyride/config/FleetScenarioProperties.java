package ua.tqs.joyride.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The fleet simulator's scenario (SCRUM-429), under {@code joyride.telemetry.scenario}: how the vehicles JoyRide adds
 * reach the simulator. Without {@code generated-file} the backend never writes a scenario, and the simulator only has
 * the committed one's vehicles.
 *
 * @param file the committed scenario, the base ({@code projI/simulator/scenario.yml})
 * @param generatedFile where to write the scenario with JoyRide's vehicles, which the simulator's start script reads
 * @param syncInterval how often to compare the vehicles with the scenario (default 30 s); read by
 *        {@code FleetScenarioService}'s schedule
 */
@ConfigurationProperties(prefix = "joyride.telemetry.scenario")
public record FleetScenarioProperties(String file, String generatedFile, Duration syncInterval) {

    public FleetScenarioProperties {
        syncInterval = syncInterval == null ? Duration.ofSeconds(30) : syncInterval;
    }
}
