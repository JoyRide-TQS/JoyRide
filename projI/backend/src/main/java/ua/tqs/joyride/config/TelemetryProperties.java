package ua.tqs.joyride.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Fleet telemetry settings (SCRUM-264), under {@code joyride.telemetry}. The backend reads the fleet simulator's
 * messages from the MQTT broker (RabbitMQ). The password comes from the environment; it is never committed.
 *
 * @param enabled whether to connect to the broker at all (off by default and in the tests)
 * @param brokerUrl the broker's MQTT address, e.g. {@code tcp://rabbitmq:1883}
 * @param username the broker user
 * @param password that user's password
 * @param clientId the backend's MQTT client id: unique on the broker, and the same across restarts so the broker keeps
 *        the events that arrive while the backend is down
 * @param fleetId the fleet whose messages are read ({@code fleet/{fleetId}/vehicles/...})
 * @param reconnectInterval how long to wait before trying again when the first connection fails (default 5 s)
 * @param silenceAfter how long without any message before the simulator is shown as down (default 1 min)
 * @param commandTtl how long a lock or unlock command stays valid: the simulator rejects one it gets later, and a reply
 *        that comes later is ignored (default 30 s, SCRUM-429)
 */
@ConfigurationProperties(prefix = "joyride.telemetry")
public record TelemetryProperties(boolean enabled, String brokerUrl, String username, String password, String clientId,
        String fleetId, Duration reconnectInterval, Duration silenceAfter, Duration commandTtl) {

    public TelemetryProperties {
        reconnectInterval = reconnectInterval == null ? Duration.ofSeconds(5) : reconnectInterval;
        silenceAfter = silenceAfter == null ? Duration.ofMinutes(1) : silenceAfter;
        commandTtl = commandTtl == null ? Duration.ofSeconds(30) : commandTtl;
    }

    /** Never prints the password. */
    @Override
    public String toString() {
        return "TelemetryProperties[enabled=" + enabled + ", brokerUrl=" + brokerUrl + ", username=" + username
                + ", clientId=" + clientId + ", fleetId=" + fleetId + "]";
    }
}
