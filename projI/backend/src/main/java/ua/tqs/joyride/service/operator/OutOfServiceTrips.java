package ua.tqs.joyride.service.operator;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.service.NotificationService;

/**
 * The scheduled trips of a vehicle taken out of service (SCRUM-56): they lose the vehicle, keep their driver and wait
 * for another one; meanwhile tourists can't find them (SCRUM-54 AC9). The tourists who booked them are told, and their
 * bookings stay as they are (agreed with the PO).
 *
 * <p>Call {@link #lock} before locking the vehicle, then {@link #takeOff} once it is locked: the trips are locked
 * first, in the order of a trip assignment (trip, then vehicle; {@link TripAssignmentService}), so the two never
 * deadlock.
 */
@Component
public class OutOfServiceTrips {

    private final TripRepository trips;
    private final BookingRepository bookings;
    private final NotificationService notifications;

    public OutOfServiceTrips(TripRepository trips, BookingRepository bookings, NotificationService notifications) {
        this.trips = trips;
        this.bookings = bookings;
        this.notifications = notifications;
    }

    /** Locks the vehicle's scheduled trips until the end of the transaction. */
    public void lock(UUID vehicleId) {
        trips.findByVehicleIdAndStatusForUpdate(vehicleId, TripState.SCHEDULED);
    }

    /**
     * Takes the vehicle off its scheduled trips and tells their tourists. The trips are read again, so a trip assigned
     * to the vehicle while the caller waited for its lock leaves it too.
     */
    public void takeOff(Vehicle vehicle) {
        for (Trip trip : trips.findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED)) {
            trip.setVehicle(null);
            tellTheBookings(trip);
        }
    }

    private void tellTheBookings(Trip trip) {
        List<Booking> booked = bookings.findByTripIdAndStatusStatusIn(trip.getId(), TripChangeService.ACTIVE_BOOKINGS);
        if (booked.isEmpty()) {
            return;
        }
        String message = TripNotices.vehicleWithdrawn(trip);
        for (Booking booking : booked) {
            notifications.notifyTourist(booking, NotificationType.TRIP_VEHICLE_WITHDRAWN, message);
        }
    }
}
