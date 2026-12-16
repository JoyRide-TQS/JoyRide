package ua.tqs.joyride.service.telemetry;

import java.util.List;

/**
 * How the platform tells the fleet simulator which vehicles it has (SCRUM-432), through the simulator's adapter
 * ({@code adapter.telemetry}). It only exists while the telemetry is on. The simulator adds the vehicles it does not
 * have yet, each from its last known state, removes those no longer given (retired) and keeps simulating the others
 * as they are: nothing restarts.
 */
public interface FleetSyncPort {

    /**
     * Gives the simulator every vehicle of the platform it can simulate. Never waits; may throw if it cannot.
     *
     * @return whether the fleet was handed to the message broker; {@code false} when it was dropped
     */
    boolean publish(List<SimulatedVehicle> fleet);
}
