package ua.tqs.joyride.service.telemetry;

import java.time.Instant;

import ua.tqs.joyride.entity.operator.FaultSeverity;

/**
 * A vehicle's current fault (SCRUM-264): its code, severity (null when unknown) and since when; {@link #NONE} when it
 * has none.
 */
public record FaultState(String code, FaultSeverity severity, Instant since) {

    public static final FaultState NONE = new FaultState(null, null, null);

    public boolean isNone() {
        return code == null;
    }
}
