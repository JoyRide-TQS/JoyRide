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
 * scheduled trip has it. A trip that starts puts it IN_USE, and one that ends frees it again (SCRUM-57). Other states
 * (maintenance, ...) belong to their own stories and are left alone.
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

    /** SCRUM-57, BR5: the vehicle's trip started, so it is IN_USE. */
    public void startUsing(Vehicle vehicle) {
        vehicle.setStatus(status(VehicleState.IN_USE));
    }

    /**
     * SCRUM-57, BR5: the vehicle's trip ended. It is AVAILABLE again, or RESERVED while it has other scheduled trips;
     * a vehicle that is not in use is left alone.
     */
    public void finishUsing(Vehicle vehicle, UUID tripId) {
        if (stateOf(vehicle) != VehicleState.IN_USE) {
            return;
        }
        boolean hasOtherTrips =
                trips.existsByVehicleIdAndStatusStatusAndIdNot(vehicle.getId(), TripState.SCHEDULED, tripId);
        vehicle.setStatus(status(hasOtherTrips ? VehicleState.RESERVED : VehicleState.AVAILABLE));
    }

    private static VehicleState stateOf(Vehicle vehicle) {
        return vehicle.getStatus() == null ? null : vehicle.getStatus().getStatus();
    }

    private VehicleStatus status(VehicleState state) {
        return statuses.findByStatus(state)
                .orElseThrow(() -> new IllegalStateException("The vehicle status " + state + " is missing."));
    }
}
