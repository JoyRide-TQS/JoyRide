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
 * no route it waits where it is. A vehicle with a fault is not unlocked ({@code VEHICLE_FAULT}).</li>
 * <li>{@code lock} while still: it is locked there. While riding it is refused with {@code NOT_AT_HUB}: the trip is
 * over, so the vehicle leaves the rest of its route and goes straight back to its hub, where the platform locks it
 * again.</li>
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

    CommandResult unlock(List<GeoPoint> trip) {
        if (mode != Mode.PARKED) {
            return CommandResult.COMPLETED;
        }
        if (fault != null) {
            return CommandResult.rejected("VEHICLE_FAULT");
        }
        route.clear();
        route.addAll(trip);
        if (hub != null && !trip.isEmpty()) {
            route.add(hub.position());
        }
        mode = route.isEmpty() ? Mode.WAITING : Mode.RIDING;
        return CommandResult.COMPLETED;
    }

    CommandResult lock() {
        if (mode == Mode.RIDING) {
            route.clear();
            if (hub != null) {
                route.add(hub.position());
            } else {
                mode = Mode.WAITING;
            }
            return CommandResult.rejected("NOT_AT_HUB");
        }
        mode = Mode.PARKED;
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
            ride(seconds * settings.rideSpeedMetresPerSecond());
            battery = clamp(battery - minutes * settings.drainPercentPerMinute());
            if (battery == 0 && mode == Mode.RIDING) {
                route.clear();
                mode = Mode.WAITING;
            }
        } else if (mode == Mode.PARKED && chargeable && atHub(settings)) {
            battery = clamp(battery + minutes * settings.chargePercentPerMinute());
        }
    }

    private void ride(double metres) {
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
            mode = Mode.WAITING;
        }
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
