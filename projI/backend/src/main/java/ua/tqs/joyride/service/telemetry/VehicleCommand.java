package ua.tqs.joyride.service.telemetry;

/** A command the platform sends to a vehicle through its telemetry source (SCRUM-429). */
public enum VehicleCommand {
    /** Lock the vehicle: its trip ended. */
    LOCK,
    /** Unlock the vehicle: its trip started. */
    UNLOCK
}
