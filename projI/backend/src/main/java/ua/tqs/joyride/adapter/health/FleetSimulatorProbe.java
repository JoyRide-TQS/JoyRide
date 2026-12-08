package ua.tqs.joyride.adapter.health;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import ua.tqs.joyride.adapter.telemetry.MqttTelemetryAdapter;
import ua.tqs.joyride.service.health.ComponentDownException;
import ua.tqs.joyride.service.health.ComponentProbe;
import ua.tqs.joyride.service.health.SystemComponent;

/**
 * Whether the fleet simulator is working (SCRUM-264), seen through the telemetry adapter: down when the backend is not
 * connected to the message broker, or when no message arrived for longer than {@code joyride.telemetry.silence-after}
 * (the simulator sends every vehicle's reading every few seconds). Only exists when the telemetry is on.
 */
public class FleetSimulatorProbe implements ComponentProbe {

    private final MqttTelemetryAdapter telemetry;
    private final Duration silenceAfter;
    private final Clock clock;

    public FleetSimulatorProbe(MqttTelemetryAdapter telemetry, Duration silenceAfter, Clock clock) {
        this.telemetry = telemetry;
        this.silenceAfter = silenceAfter;
        this.clock = clock;
    }

    @Override
    public SystemComponent component() {
        return SystemComponent.FLEET_SIMULATOR;
    }

    @Override
    public void probe() {
        if (!telemetry.isConnected()) {
            throw new ComponentDownException("Message broker unreachable");
        }
        Instant now = clock.instant();
        boolean silent = telemetry.lastActivityAt()
                .map(last -> Duration.between(last, now).compareTo(silenceAfter) > 0)
                .orElse(true);
        if (silent) {
            throw new ComponentDownException("No telemetry received");
        }
    }
}
