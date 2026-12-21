package ua.tqs.joyride.service.telemetry;

import java.util.List;

/**
 * The vehicle command port (SCRUM-429): how the platform asks a vehicle to lock or unlock, through the fleet
 * simulator's adapter ({@code adapter.telemetry}). It only exists while the telemetry is on. Sending is fire and
 * forget: the vehicle's next readings show whether it worked, and the adapter logs a reply that says it did not.
 */
public interface VehicleCommandPort {

    /**
     * Sends the command to the vehicle with this code. Never waits for the vehicle; may throw if it cannot even be
     * sent (the caller logs it). An unlock carries the route the vehicle rides, its trip's stops in order (SCRUM-432);
     * none leaves it where it is.
     */
    void send(String vehicleCode, VehicleCommand command, List<RoutePoint> route);

    /** Sends the command with no route. */
    default void send(String vehicleCode, VehicleCommand command) {
        send(vehicleCode, command, List.of());
    }
}
