package ua.tqs.joyride.simulator.fleet;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/**
 * The simulated fleet (SCRUM-432): the vehicles the platform gave, what they report on every tick, and how they answer
 * commands. Without I/O and not thread-safe: one thread uses it (the simulation's).
 *
 * <p>The platform gives its vehicles again and again ({@link #apply}): a vehicle the fleet does not have yet starts from
 * its last known state, parked and locked, or riding on along its trip's route if it is on a trip (the simulator
 * restarted during it); the others keep their own state, and only follow a change of hub. A vehicle the platform no
 * longer gives (retired, or its code changed) leaves the fleet.
 */
public final class Fleet {

    /** The faults a vehicle can get at random, and their severity. */
    static final Map<String, String> FAULTS = Map.of(
            "FLAT_TIRE", "WARNING",
            "BRAKE_WEAR", "WARNING",
            "BATTERY_OVERHEAT", "CRITICAL");
    private static final List<String> FAULT_CODES = FAULTS.keySet().stream().sorted().toList();

    private final Settings settings;
    private final Random random;
    private final Map<String, SimulatedVehicle> vehicles = new TreeMap<>();
    private final List<FaultEvent> pendingEvents = new ArrayList<>();

    public Fleet(Settings settings, Random random) {
        this.settings = settings;
        this.random = random;
    }

    /**
     * Makes the fleet the platform's: adds the vehicles it does not have yet, each at its last position (or else at its
     * hub), with its last energy level (or else full) and its fault, parked and locked, or riding on along the route
     * of its trip in progress; and removes those not given. A vehicle with neither a position nor a hub is left out.
     */
    public Changes apply(List<FleetEntry> entries, Instant now) {
        Set<String> given = new HashSet<>();
        entries.forEach(entry -> given.add(entry.vehicleId()));
        List<String> removed = new ArrayList<>();
        vehicles.keySet().removeIf(vehicleId -> {
            boolean gone = !given.contains(vehicleId);
            if (gone) {
                removed.add(vehicleId);
            }
            return gone;
        });
        List<String> added = new ArrayList<>();
        for (FleetEntry entry : entries) {
            boolean chargeable = isChargeable(entry.energyType());
            SimulatedVehicle known = vehicles.get(entry.vehicleId());
            if (known != null) {
                known.keptAt(entry.hub(), chargeable);
                continue;
            }
            GeoPoint start = entry.position() != null ? entry.position()
                    : entry.hub() != null ? entry.hub().position() : null;
            if (start == null) {
                continue;
            }
            double battery = entry.batteryPercent() == null ? 100 : entry.batteryPercent();
            SimulatedVehicle vehicle = new SimulatedVehicle(entry.vehicleId(), entry.hub(), start, battery, chargeable);
            if (entry.faultCode() != null) {
                vehicle.raise(new Fault(entry.faultCode(), FAULTS.getOrDefault(entry.faultCode(), "WARNING"), now,
                        now.plus(settings.faultDuration())));
            }
            if (!entry.route().isEmpty()) {
                vehicle.rideOn(entry.route());
            }
            vehicles.put(entry.vehicleId(), vehicle);
            added.add(entry.vehicleId());
        }
        return new Changes(added, removed);
    }

    /** The vehicle with this code. */
    public Optional<SimulatedVehicle> vehicle(String vehicleId) {
        return Optional.ofNullable(vehicles.get(vehicleId));
    }

    public int size() {
        return vehicles.size();
    }

    /**
     * Answers a command: {@code lock}, {@code unlock} (with the route to ride), {@code ping} or {@code repair}. One
     * received after its {@code expiresAt} is rejected with {@code EXPIRED} and not applied (at exactly
     * {@code expiresAt} it is still on time); one to a vehicle the fleet does not have, with {@code UNKNOWN_VEHICLE}.
     *
     * @throws IllegalArgumentException for any other command
     */
    public CommandResult command(String vehicleId, String command, List<GeoPoint> route, Instant expiresAt,
            Instant now) {
        if (!List.of("lock", "unlock", "ping", "repair").contains(command)) {
            throw new IllegalArgumentException("Unknown command " + command);
        }
        if (expiresAt != null && now.isAfter(expiresAt)) {
            return CommandResult.rejected("EXPIRED");
        }
        SimulatedVehicle vehicle = vehicles.get(vehicleId);
        if (vehicle == null) {
            return CommandResult.rejected("UNKNOWN_VEHICLE");
        }
        return switch (command) {
            case "lock" -> vehicle.lock();
            case "unlock" -> vehicle.unlock(route);
            case "repair" -> {
                vehicle.repair().ifPresent(fault -> pendingEvents.add(
                        new FaultEvent(vehicleId, now, false, fault.code(), fault.severity())));
                yield CommandResult.COMPLETED;
            }
            default -> CommandResult.COMPLETED;
        };
    }

    /**
     * Moves every vehicle on by {@code elapsed}, raises and clears faults, and returns what to publish: one reading per
     * vehicle, and the fault events since the last tick.
     */
    public Tick tick(Instant now, Duration elapsed) {
        double seconds = elapsed.toMillis() / 1000.0;
        List<FaultEvent> events = new ArrayList<>(pendingEvents);
        pendingEvents.clear();
        List<Reading> readings = new ArrayList<>();
        for (SimulatedVehicle vehicle : vehicles.values()) {
            vehicle.advance(seconds, settings);
            faults(vehicle, now, events);
            readings.add(vehicle.reading(now, settings));
        }
        return new Tick(readings, events);
    }

    private void faults(SimulatedVehicle vehicle, Instant now, List<FaultEvent> events) {
        Optional<Fault> current = vehicle.fault();
        if (current.isPresent()) {
            if (!now.isBefore(current.get().clearsAt())) {
                vehicle.repair();
                events.add(new FaultEvent(vehicle.id(), now, false, current.get().code(), current.get().severity()));
            }
            return;
        }
        if (settings.faultProbability() > 0 && random.nextDouble() < settings.faultProbability()) {
            String code = FAULT_CODES.get(random.nextInt(FAULT_CODES.size()));
            Fault fault = new Fault(code, FAULTS.get(code), now, now.plus(settings.faultDuration()));
            vehicle.raise(fault);
            events.add(new FaultEvent(vehicle.id(), now, true, code, fault.severity()));
        }
    }

    private static boolean isChargeable(String energyType) {
        if (energyType == null) {
            return true;
        }
        String type = energyType.toUpperCase(Locale.ROOT);
        return "ELECTRIC".equals(type) || "HYBRID".equals(type);
    }

    /** The codes of the vehicles that {@link #apply} added and removed. */
    public record Changes(List<String> added, List<String> removed) {
    }

    /** What one tick publishes. */
    public record Tick(List<Reading> readings, List<FaultEvent> events) {
    }
}
