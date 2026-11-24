package ua.tqs.joyride.service.operator;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.NotificationService;
import ua.tqs.joyride.service.payment.BookingRefunds;

/**
 * Cancelling a trip of the operator's company (SCRUM-55). The trip becomes CANCELLED, so tourists no longer find it,
 * and frees its vehicle and driver (AC6); the vehicle is AVAILABLE again unless it has other scheduled trips
 * (SCRUM-56). Its bookings are cancelled: those paid online are refunded in full (AC7), the others are not (AC8), and
 * every tourist is told. Only this trip's bookings change, even inside an itinerary (AC9).
 * Only the company's own (AC11) scheduled (AC10) trips are cancelled.
 */
@Service
@Transactional
public class TripCancellationService {

    private final TripRepository trips;
    private final TripStatusRepository tripStatuses;
    private final BookingRepository bookings;
    private final BookingStatusRepository bookingStatuses;
    private final BookingRefunds refunds;
    private final NotificationService notifications;
    private final CurrentUserProvider currentUser;
    private final VehicleReservations reservations;

    @SuppressWarnings("java:S107") // the repositories, refunds, notifications, the user and the vehicles it frees
    public TripCancellationService(TripRepository trips, TripStatusRepository tripStatuses,
            BookingRepository bookings, BookingStatusRepository bookingStatuses, BookingRefunds refunds,
            NotificationService notifications, CurrentUserProvider currentUser, VehicleReservations reservations) {
        this.trips = trips;
        this.tripStatuses = tripStatuses;
        this.bookings = bookings;
        this.bookingStatuses = bookingStatuses;
        this.refunds = refunds;
        this.notifications = notifications;
        this.currentUser = currentUser;
        this.reservations = reservations;
    }

    /** The state an operator sets on a trip here: only CANCELLED; starting and ending are TripProgressService's. */
    public CompanyTripResponse changeState(UUID id, TripState target) {
        if (target != TripState.CANCELLED) {
            throw new BusinessRuleException("A trip can be cancelled, started or ended, but not made scheduled again.");
        }
        return cancelTrip(id);
    }

    public CompanyTripResponse cancelTrip(UUID id) {
        Trip trip = TripAccess.findOwnTrip(trips, id, TripAccess.operatorCompanyId(currentUser));
        TripAccess.ensureScheduled(trip, "cancelled");

        trip.setStatus(tripStatuses.findByStatus(TripState.CANCELLED)
                .orElseThrow(() -> new IllegalStateException("The trip status CANCELLED is missing.")));
        Vehicle vehicle = trip.getVehicle();
        trip.setVehicle(null);
        trip.setDriver(null);
        if (vehicle != null) {
            reservations.release(vehicle, trip.getId()); // SCRUM-56: available again, unless it has other trips
        }
        cancelTheBookings(trip);
        return TripAccess.toResponse(trip);
    }

    /**
     * AC7, AC8: each booking is refunded if it was paid online, cancelled, and its tourist told. The bookings are
     * locked, so a tourist cancelling theirs at the same moment is refused or refunded, never both (BR27, SCRUM-61).
     */
    private void cancelTheBookings(Trip trip) {
        BookingStatus cancelled = bookingStatuses.findByStatus(BookingState.CANCELLED)
                .orElseThrow(() -> new IllegalStateException("The booking status CANCELLED is missing."));
        for (Booking booking : bookings.lockByTripIdAndStatusIn(trip.getId(), TripChangeService.ACTIVE_BOOKINGS)) {
            boolean refunded = refunds.refundIfPaidOnline(booking);
            booking.setStatus(cancelled);
            notifications.notifyTourist(booking, NotificationType.TRIP_CANCELLED,
                    TripNotices.cancelled(trip, booking, refunded));
        }
    }
}
