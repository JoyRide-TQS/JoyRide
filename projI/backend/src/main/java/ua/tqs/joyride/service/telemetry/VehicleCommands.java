package ua.tqs.joyride.service.telemetry;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ua.tqs.joyride.entity.operator.Vehicle;

/**
 * Sends a vehicle's lock and unlock commands (SCRUM-429) once the change that needs them is committed: a trip that
 * rolls back sends nothing (AC3). Outside a transaction the command goes at once.
 *
 * <p>A command never makes the change that needs it fail (AC8): with the telemetry off (no {@link VehicleCommandPort})
 * or a command that cannot be sent, it is logged and dropped. A vehicle without a code is not known to the simulator,
 * so it gets no command (AC9).
 */
@Component
public class VehicleCommands {

    private static final Logger log = LoggerFactory.getLogger(VehicleCommands.class);

    private final ObjectProvider<VehicleCommandPort> port;

    public VehicleCommands(ObjectProvider<VehicleCommandPort> port) {
        this.port = port;
    }

    /** Locks the vehicle after the commit: its trip ended, or it is unlocked with no trip in progress. */
    public void lockAfterCommit(Vehicle vehicle) {
        afterCommit(vehicle.getCode(), VehicleCommand.LOCK, List.of());
    }

    /** Unlocks the vehicle after the commit: its trip started, and the vehicle rides its route (SCRUM-432). */
    public void unlockAfterCommit(Vehicle vehicle, List<RoutePoint> route) {
        afterCommit(vehicle.getCode(), VehicleCommand.UNLOCK, List.copyOf(route));
    }

    private void afterCommit(String vehicleCode, VehicleCommand command, List<RoutePoint> route) {
        if (vehicleCode == null || vehicleCode.isBlank()) {
            log.debug("No {} sent: the vehicle has no code", command);
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            send(vehicleCode, command, route);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                send(vehicleCode, command, route);
            }
        });
    }

    private void send(String vehicleCode, VehicleCommand command, List<RoutePoint> route) {
        VehicleCommandPort commands = port.getIfAvailable();
        if (commands == null) {
            log.warn("Command {} of vehicle {} not sent: the fleet telemetry is off", command, vehicleCode);
            return;
        }
        try {
            commands.send(vehicleCode, command, route);
        } catch (RuntimeException e) {
            log.warn("Command {} of vehicle {} not sent ({})", command, vehicleCode, e.getClass().getSimpleName());
        }
    }
}
