package ua.tqs.joyride.service.operator;

import java.util.UUID;

import org.springframework.stereotype.Component;

import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleStatus;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;

/**
 * A vehicle is RESERVED while it has at least one scheduled trip (SCRUM-56 AC1, AC9). Assigning it to a trip reserves
 * an AVAILABLE vehicle; taking it off a trip (replaced, or the trip cancelled) makes it AVAILABLE again once no other
 * scheduled trip has it. Other states (in use, maintenance, ...) belong to their own stories and are left alone.
 */
@Component
public class VehicleReservations {

    private final TripRepository trips;
    private final VehicleStatusRepository statuses;

    public VehicleReservations(TripRepository trips, VehicleStatusRepository statuses) {
        this.trips = trips;
        this.statuses = statuses;
    }

    /** The vehicle was assigned to a trip. */
    public void reserve(Vehicle vehicle) {
        if (stateOf(vehicle) == VehicleState.AVAILABLE) {
            vehicle.setStatus(status(VehicleState.RESERVED));
        }
    }

    /** The vehicle no longer runs this trip. */
    public void release(Vehicle vehicle, UUID tripId) {
        if (stateOf(vehicle) == VehicleState.RESERVED
                && !trips.existsByVehicleIdAndStatusStatusAndIdNot(vehicle.getId(), TripState.SCHEDULED, tripId)) {
            vehicle.setStatus(status(VehicleState.AVAILABLE));
        }
    }

    private static VehicleState stateOf(Vehicle vehicle) {
        return vehicle.getStatus() == null ? null : vehicle.getStatus().getStatus();
    }

    private VehicleStatus status(VehicleState state) {
        return statuses.findByStatus(state)
                .orElseThrow(() -> new IllegalStateException("The vehicle status " + state + " is missing."));
    }
}
