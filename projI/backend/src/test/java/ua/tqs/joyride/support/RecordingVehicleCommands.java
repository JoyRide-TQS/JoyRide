package ua.tqs.joyride.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import ua.tqs.joyride.service.telemetry.RoutePoint;
import ua.tqs.joyride.service.telemetry.VehicleCommand;
import ua.tqs.joyride.service.telemetry.VehicleCommandPort;

/**
 * Test stand-in for the fleet simulator's command adapter (SCRUM-429): keeps every command sent, instead of publishing
 * it to the broker. Without it the tests have no {@link VehicleCommandPort}: the telemetry is off.
 */
public class RecordingVehicleCommands implements VehicleCommandPort {

    /** A command sent to a vehicle. */
    public record Sent(String vehicleCode, VehicleCommand command) {
    }

    private final List<Sent> sent = new CopyOnWriteArrayList<>();

    private final List<List<RoutePoint>> routes = new CopyOnWriteArrayList<>();

    @Override
    public void send(String vehicleCode, VehicleCommand command, List<RoutePoint> route) {
        sent.add(new Sent(vehicleCode, command));
        routes.add(List.copyOf(route));
    }

    /** The route each command carried (SCRUM-432), in the order of {@link #sent()}. */
    public List<List<RoutePoint>> routes() {
        return List.copyOf(routes);
    }

    /** The commands sent so far, oldest first. */
    public List<Sent> sent() {
        return List.copyOf(sent);
    }

    public void reset() {
        sent.clear();
        routes.clear();
    }
}
