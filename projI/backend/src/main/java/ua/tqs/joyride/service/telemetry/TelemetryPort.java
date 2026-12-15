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

    /**
     * The source needs the platform's vehicles now (SCRUM-432): the simulator started and knows none, or the backend
     * (re)connected and may have missed that. They are given at once.
     */
    void syncFleet();
}
