package ua.tqs.joyride.service.telemetry;

import java.util.regex.Pattern;

import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;

/** Which vehicles the fleet simulator simulates (SCRUM-432), without I/O. */
public final class FleetSyncRules {

    /** The simulator's identifiers: a code that does not match cannot be simulated. */
    private static final Pattern SIMULATOR_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private FleetSyncRules() {
    }

    /** Whether the simulator can have a vehicle with this code. */
    public static boolean isSimulatorId(String code) {
        return code != null && SIMULATOR_ID.matcher(code).matches();
    }

    /** A vehicle in the fleet with a code the simulator can use; a retired one has left the fleet. */
    public static boolean isSimulated(Vehicle vehicle) {
        boolean retired = vehicle.getStatus() != null && vehicle.getStatus().getStatus() == VehicleState.RETIRED;
        return !retired && isSimulatorId(vehicle.getCode());
    }
}
