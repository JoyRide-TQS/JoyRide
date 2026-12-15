package ua.tqs.joyride.service.telemetry;

import java.util.List;

/**
 * How the platform tells the fleet simulator which vehicles it has (SCRUM-432), through the simulator's adapter
 * ({@code adapter.telemetry}). It only exists while the telemetry is on. The simulator adds the vehicles it does not
 * have yet, each from its last known state, and keeps simulating the others as they are: nothing restarts.
 */
public interface FleetSyncPort {

    /** Gives the simulator every vehicle of the platform it can simulate. Never waits; may throw if it cannot. */
    void publish(List<SimulatedVehicle> fleet);
}
