package ua.tqs.joyride.entity.operator;

/**
 * How serious a vehicle's fault is, as the fleet telemetry reports it (SCRUM-264). The values must match the CHECK
 * constraint on {@code vehicle.fault_severity}.
 */
public enum FaultSeverity {
    INFO,
    WARNING,
    CRITICAL
}
