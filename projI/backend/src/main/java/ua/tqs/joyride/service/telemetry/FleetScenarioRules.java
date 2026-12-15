package ua.tqs.joyride.service.telemetry;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;

/**
 * When the fleet simulator gets a new scenario (SCRUM-429), without I/O. A vehicle JoyRide adds gets telemetry only
 * once the simulator restarts on a scenario that has it, and a restart puts every vehicle back parked and locked at a
 * hub. So the scenario is only replaced while that is already the whole fleet's state: no trip loses its vehicle.
 */
public final class FleetScenarioRules {

    /** The simulator's identifiers: a code that does not match cannot be in its scenario. */
    private static final Pattern SIMULATOR_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private FleetScenarioRules() {
    }

    /** Whether the simulator can have a vehicle with this code. */
    public static boolean isSimulatorId(String code) {
        return code != null && SIMULATOR_ID.matcher(code).matches();
    }

    /**
     * The codes the simulator's scenario lacks, in upper case and in order. Codes are compared ignoring case, as the
     * telemetry finds a vehicle by its code.
     */
    public static SortedSet<String> missing(Set<String> inScenario, Collection<String> codes) {
        Set<String> known = inScenario.stream().map(FleetScenarioRules::upper).collect(Collectors.toSet());
        return codes.stream().map(FleetScenarioRules::upper).filter(code -> !known.contains(code))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    /**
     * Whether the simulator can restart now without changing any vehicle's state: no vehicle is on a trip in progress
     * ({@code IN_USE}) or reports itself unlocked. An unlocked one rides, waits at the end of its trip, or is about to
     * be locked again ({@link TelemetryRules#needsLock}). One that never reported is neither.
     */
    public static boolean canRestart(Collection<Vehicle> fleet) {
        return fleet.stream().noneMatch(vehicle -> isInUse(vehicle) || Boolean.FALSE.equals(vehicle.getLocked()));
    }

    private static boolean isInUse(Vehicle vehicle) {
        return vehicle.getStatus() != null && vehicle.getStatus().getStatus() == VehicleState.IN_USE;
    }

    private static String upper(String code) {
        return code.toUpperCase(Locale.ROOT);
    }
}
