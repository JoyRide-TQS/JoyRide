package ua.tqs.joyride.service.telemetry;

import java.util.List;
import java.util.Set;

/**
 * The fleet simulator's scenario (SCRUM-429): which vehicles it simulates. The simulator reads its scenario only when
 * it starts and takes no vehicle while it runs, so a vehicle JoyRide adds gets telemetry only from a new scenario,
 * which restarts the simulator. The adapter ({@code adapter.telemetry}) writes it; it only exists while the telemetry
 * is on and a file is set for it.
 */
public interface FleetScenarioPort {

    /** The codes of the vehicles the simulator's current scenario has, as written there. */
    Set<String> vehicleCodes();

    /**
     * Gives the simulator a new scenario with these vehicles, each starting from its last known state, and keeps the
     * scenario's other vehicles. The simulator restarts on it: every vehicle starts parked and locked at a hub.
     */
    void publish(List<ScenarioVehicle> fleet);
}
