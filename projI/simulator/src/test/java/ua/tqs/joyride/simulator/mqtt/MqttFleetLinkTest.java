package ua.tqs.joyride.simulator.mqtt;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** SCRUM-432: a subscription the broker refuses (QoS 0x80 in its SUBACK) is tried again, not taken as done. */
class MqttFleetLinkTest {

    @Test
    void everySubscriptionGrantedIsNotRefused() {
        assertThat(MqttFleetLink.isRefused(new int[] {1, 1, 0})).isFalse();
    }

    @Test
    void anySubscriptionRefusedIsRefused() {
        assertThat(MqttFleetLink.isRefused(new int[] {1, 0x80})).isTrue();
    }

    @Test
    void noGrantedQosIsRefused() {
        assertThat(MqttFleetLink.isRefused(null)).isTrue();
    }
}
