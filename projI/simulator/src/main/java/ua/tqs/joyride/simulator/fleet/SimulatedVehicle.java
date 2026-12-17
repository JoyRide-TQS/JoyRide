package ua.tqs.joyride.simulator.fleet;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/**
 * One vehicle of the fleet, as a small state machine: {@link Mode#PARKED} (locked), {@link Mode#RIDING} along its
 * route, or {@link Mode#WAITING} unlocked for the platform to lock it. Not thread-safe: the {@link Fleet} uses it on
 * one thread.
 *
 * <ul>
 * <li>{@code unlock} with a route: it rides the route's points in order, then back to its hub, and waits there. With
 * no route it waits where it is. A vehicle with a fault is not unlocked ({@code VEHICLE_FAULT}). An unlocked vehicle
 * takes a new trip's route too (its last trip ended, and the lock has not come yet), but not its current trip's again
 * (a repeated message).</li>
 * <li>{@code lock} while still: it is locked there. While riding it is refused with {@code NOT_AT_HUB}: the trip is
 * over, so the vehicle leaves the rest of its route and goes straight back to its hub, and locks itself as soon as it
 * stops (there, or wherever its energy runs out). One with no hub is locked where it is.</li>
 * <li>Its energy drains while riding, and charges while parked at its hub if it is electric or hybrid. With no energy
 * left it stops and waits where it is.</li>
 * </ul>
 */
public final class SimulatedVehicle {

    private final String id;
    private Hub hub;
    private GeoPoint position;
    private double battery;
    private boolean chargeable;
    private Mode mode = Mode.PARKED;
    private final Deque<GeoPoint> route = new ArrayDeque<>();
    /** The stops of the trip it was last unlocked for, to tell a repeated unlock from a new trip's. */
    private List<GeoPoint> trip = List.of();
    /** The platform asked to lock it while it rode: it locks itself as soon as it stops. */
    private boolean lockRequested;
    private Fault fault;

    SimulatedVehicle(String id, Hub hub, GeoPoint position, double battery, boolean chargeable) {
        this.id = id;
        this.hub = hub;
        this.position = position;
        this.battery = clamp(battery);
        this.chargeable = chargeable;
    }

    public String id() {
        return id;
    }

    public Mode mode() {
        return mode;
    }

    public GeoPoint position() {
        return position;
    }

    public double battery() {
        return battery;
    }

    public Optional<Fault> fault() {
        return Optional.ofNullable(fault);
    }

    /** The points still to ride, in order. */
    public List<GeoPoint> route() {
        return List.copyOf(route);
    }

    CommandResult unlock(List<GeoPoint> stops) {
        boolean unlocked = mode != Mode.PARKED;
        if (unlocked && (stops.isEmpty() || !lockRequested && stops.equals(trip))) {
            // Already unlocked: with no route, or for the trip it rides (a repeated unlock), nothing changes
            return CommandResult.COMPLETED;
        }
        if (fault != null) {
            return CommandResult.rejected("VEHICLE_FAULT");
        }
        ride(stops, stops);
        return CommandResult.COMPLETED;
    }

    /**
     * Rides on along the trip it was on when the simulator restarted: from the stop nearest to where it is, then back
     * to its hub.
     */
    void rideOn(List<GeoPoint> stops) {
        int nearest = 0;
        for (int i = 1; i < stops.size(); i++) {
            if (position.metresTo(stops.get(i)) < position.metresTo(stops.get(nearest))) {
                nearest = i;
            }
        }
        ride(stops, stops.subList(nearest, stops.size()));
    }

    private void ride(List<GeoPoint> stops, List<GeoPoint> left) {
        trip = List.copyOf(stops);
        lockRequested = false;
        route.clear();
        route.addAll(left);
        if (hub != null && !left.isEmpty()) {
            route.add(hub.position());
        }
        mode = route.isEmpty() ? Mode.WAITING : Mode.RIDING;
    }

    CommandResult lock() {
        if (mode == Mode.RIDING && hub != null) {
            route.clear();
            route.add(hub.position());
            lockRequested = true;
            return CommandResult.rejected("NOT_AT_HUB");
        }
        route.clear();
        mode = Mode.PARKED;
        lockRequested = false;
        return CommandResult.COMPLETED;
    }

    /** Clears its fault (the platform's {@code repair}). */
    Optional<Fault> repair() {
        Optional<Fault> cleared = fault();
        fault = null;
        return cleared;
    }

    /** Moves it on by {@code seconds}: riding, draining or charging. */
    void advance(double seconds, Settings settings) {
        double minutes = seconds / 60;
        if (mode == Mode.RIDING) {
            move(seconds * settings.rideSpeedMetresPerSecond());
            battery = clamp(battery - minutes * settings.drainPercentPerMinute());
            if (battery == 0 && mode == Mode.RIDING) {
                stop();
            }
        } else if (mode == Mode.PARKED && chargeable && atHub(settings)) {
            battery = clamp(battery + minutes * settings.chargePercentPerMinute());
        }
    }

    private void move(double metres) {
        double left = metres;
        while (left > 0 && !route.isEmpty()) {
            GeoPoint next = route.peekFirst();
            double distance = position.metresTo(next);
            if (distance <= left) {
                position = next;
                route.removeFirst();
                left -= distance;
            } else {
                position = position.towards(next, left);
                left = 0;
            }
        }
        if (route.isEmpty()) {
            stop();
        }
    }

    /** It stops riding: locked if the platform asked while it rode, else unlocked, waiting for the platform. */
    private void stop() {
        route.clear();
        mode = lockRequested ? Mode.PARKED : Mode.WAITING;
        lockRequested = false;
    }

    /** Whether it is at its hub: still, and close enough. */
    boolean atHub(Settings settings) {
        return mode != Mode.RIDING && hub != null && position.metresTo(hub.position()) <= settings.hubRadiusMetres();
    }

    Reading reading(Instant at, Settings settings) {
        return new Reading(id, at, round(battery), mode == Mode.PARKED, position,
                atHub(settings) ? hub.id() : null, mode == Mode.RIDING ? settings.rideSpeedKmh() : 0,
                fault == null ? null : fault.code());
    }

    void raise(Fault raised) {
        fault = raised;
    }

    /**
     * The platform moved it to another hub. A parked vehicle is taken there; one on a trip goes back there at the end.
     */
    void keptAt(Hub newHub, boolean newChargeable) {
        chargeable = newChargeable;
        if (newHub == null || newHub.equals(hub)) {
            return;
        }
        hub = newHub;
        if (mode == Mode.PARKED) {
            position = newHub.position();
        }
    }

    private static double clamp(double value) {
        return Math.max(0, Math.min(100, value));
    }

    /** Two decimals, like the platform stores it. */
    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
