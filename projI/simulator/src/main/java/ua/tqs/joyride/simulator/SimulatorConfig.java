package ua.tqs.joyride.simulator;

import java.time.Clock;
import java.util.Random;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.simulator.fleet.Fleet;
import ua.tqs.joyride.simulator.fleet.Settings;
import ua.tqs.joyride.simulator.mqtt.FleetMessages;
import ua.tqs.joyride.simulator.mqtt.MqttFleetLink;

/** Builds the simulation from {@link SimulatorProperties}; a setting out of range stops it from starting. */
@Configuration
@EnableConfigurationProperties(SimulatorProperties.class)
public class SimulatorConfig {

    @Bean
    public MqttFleetLink mqttFleetLink(SimulatorProperties properties) {
        if (properties.tick().isNegative() || properties.tick().isZero()) {
            throw new IllegalStateException("simulator.tick must be positive");
        }
        Settings settings = new Settings(properties.rideSpeedKmh(), properties.drainPercentPerMinute(),
                properties.chargePercentPerMinute(), properties.faultProbability(), properties.faultDuration(),
                properties.hubRadiusMetres());
        Random random = properties.seed() == null ? new Random() : new Random(properties.seed());
        SimulatorProperties.Mqtt mqtt = properties.mqtt();
        return new MqttFleetLink(mqtt.brokerUrl(), mqtt.clientId(), mqtt.username(), mqtt.password(),
                new FleetMessages(JsonMapper.builder().build(), properties.fleetId()), new Fleet(settings, random),
                Clock.systemUTC(), properties.tick(), mqtt.reconnectInterval());
    }
}
