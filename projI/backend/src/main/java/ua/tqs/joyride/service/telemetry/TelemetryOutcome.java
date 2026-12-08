package ua.tqs.joyride.service.telemetry;

/** What became of a telemetry message (SCRUM-264). */
public enum TelemetryOutcome {
    /** The vehicle's state now reflects it. */
    APPLIED,
    /** Older than what the vehicle already reported (a retained or repeated message): nothing changed. */
    STALE,
    /** No vehicle on the platform has that code: nothing changed. */
    UNKNOWN_VEHICLE
}
