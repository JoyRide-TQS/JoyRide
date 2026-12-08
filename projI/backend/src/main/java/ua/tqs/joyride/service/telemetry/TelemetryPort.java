package ua.tqs.joyride.service.telemetry;

/**
 * The telemetry port (SCRUM-264): how a telemetry source, such as the fleet simulator's adapter
 * ({@code adapter.telemetry}), hands the platform what its vehicles report. The source's own message format never
 * reaches the services, so the simulator can be replaced without changing them.
 */
public interface TelemetryPort {

    /** Records a reading of a vehicle's energy, lock state, position and fault. */
    TelemetryOutcome record(VehicleReading reading);

    /** Records that a vehicle's fault appeared or went away. */
    TelemetryOutcome record(VehicleFaultEvent event);
}
