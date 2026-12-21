package ua.tqs.joyride.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import ua.tqs.joyride.simulator.SimulatorProperties.Mqtt;

class SimulatorConfigTest {

    @Test
    void leftOutSettingsHaveTheirDefaults() {
        SimulatorProperties properties = new SimulatorProperties(null, null, null, null, null, null, null, null, null,
                null);

        assertThat(properties.fleetId()).isEqualTo("joyride");
        assertThat(properties.tick()).isEqualTo(Duration.ofSeconds(10));
        assertThat(properties.rideSpeedKmh()).isEqualTo(15.0);
        assertThat(properties.drainPercentPerMinute()).isEqualTo(1.0);
        assertThat(properties.chargePercentPerMinute()).isEqualTo(2.0);
        assertThat(properties.faultProbability()).isZero();
        assertThat(properties.faultDuration()).isEqualTo(Duration.ofMinutes(10));
        assertThat(properties.hubRadiusMetres()).isEqualTo(25.0);
        assertThat(properties.mqtt().brokerUrl()).isEqualTo("tcp://localhost:1883");
        assertThat(properties.mqtt().clientId()).isEqualTo("joyride-simulator");
        assertThat(properties.mqtt().reconnectInterval()).isEqualTo(Duration.ofSeconds(5));
    }

    @Test
    void theBrokersPasswordIsNeverPrinted() {
        Mqtt mqtt = new Mqtt("rabbitmq", 1883, "joyride", "secret-test-value", null, null);

        assertThat(mqtt.toString()).doesNotContain("secret-test-value").contains("rabbitmq");
    }

    @Test
    void buildsTheSimulation() {
        SimulatorProperties properties = new SimulatorProperties(null, null, null, null, null, null, null, null, null,
                7L);

        assertThat(new SimulatorConfig().mqttFleetLink(properties).isRunning()).isFalse();
    }

    @Test
    void aTickThatIsNotPositiveStopsItFromStarting() {
        SimulatorProperties properties = new SimulatorProperties(null, null, Duration.ZERO, null, null, null, null,
                null, null, null);

        assertThatThrownBy(() -> new SimulatorConfig().mqttFleetLink(properties))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("simulator.tick");
    }

    @Test
    void aSettingOutOfRangeStopsItFromStarting() {
        SimulatorProperties properties = new SimulatorProperties(null, null, null, 0.0, null, null, null, null, null,
                null);

        assertThatThrownBy(() -> new SimulatorConfig().mqttFleetLink(properties))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
