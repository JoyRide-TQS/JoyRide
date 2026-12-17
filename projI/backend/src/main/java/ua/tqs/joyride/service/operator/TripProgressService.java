package ua.tqs.joyride.service.operator;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.telemetry.RoutePoint;
import ua.tqs.joyride.service.telemetry.VehicleCommands;

/**
 * Starting and ending a trip of the operator's company by hand (SCRUM-57), at the time the operator enters: the current
 * time or a past one (AC1, AC2).
 * <ul>
 * <li>Starting needs a SCHEDULED trip with a vehicle and a driver, not before its scheduled start (agreed with the PO);
 * the vehicle must be free and the driver not on another trip in progress. The trip is IN_PROGRESS, its vehicle IN_USE
 * (BR5) and its unpaid bookings EXPIRED, as nobody can pay for a trip that already started.</li>
 * <li>Ending needs a trip IN_PROGRESS, after its actual start. The trip is COMPLETED, its vehicle AVAILABLE again, or
 * RESERVED while it has other scheduled trips (BR5), its driver free for other trips, and its paid bookings
 * COMPLETED.</li>
 * </ul>
 * Only the company's own trips (AC8, BR3). Once the change is committed, the vehicle is unlocked when its trip starts
 * and locked when it ends (SCRUM-429), so its telemetry follows the trip; a command that cannot be sent never stops
 * the trip.
 */
@Service
@Transactional
public class TripProgressService {

    /** The states a vehicle can start a trip in: RESERVED by its trips, or AVAILABLE. */
    private static final Set<VehicleState> FREE = Set.of(VehicleState.AVAILABLE, VehicleState.RESERVED);

    private final TripRepository trips;
    private final VehicleRepository vehicles;
    private final DriverRepository drivers;
    private final TripStatusRepository tripStatuses;
    private final BookingRepository bookings;
    private final BookingStatusRepository bookingStatuses;
    private final VehicleReservations reservations;
    private final VehicleCommands commands;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    @SuppressWarnings("java:S107") // the repositories, the vehicles it uses and commands, the user and the clock
    public TripProgressService(TripRepository trips, VehicleRepository vehicles, DriverRepository drivers,
            TripStatusRepository tripStatuses, BookingRepository bookings, BookingStatusRepository bookingStatuses,
            VehicleReservations reservations, VehicleCommands commands, CurrentUserProvider currentUser,
            Clock clock) {
        this.trips = trips;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.tripStatuses = tripStatuses;
        this.bookings = bookings;
        this.bookingStatuses = bookingStatuses;
        this.reservations = reservations;
        this.commands = commands;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * AC1: the trip started at this time. The trip, its vehicle and its driver are locked, in the order of a trip
     * assignment (TripAssignmentService), so two trips can't start with the same vehicle or driver, nor a tourist book
     * a trip while it starts, and the two never deadlock. Its unpaid bookings are locked last, in the order in which
     * Stripe's report of a payment locks them (PaymentService): the report comes first and its booking stays
     * CONFIRMED, or it comes after and finds it EXPIRED, so the payment is refunded (SCRUM-446).
     */
    public CompanyTripResponse startTrip(UUID id, Instant at) {
        Trip trip = TripAccess.findOwnTripForUpdate(trips, id, TripAccess.operatorCompanyId(currentUser));
        TripAccess.ensureScheduled(trip, "started");
        if (trip.getVehicle() == null || trip.getDriver() == null) {
            throw new BusinessRuleException("Only a trip with a vehicle and a driver can be started.");
        }
        Vehicle vehicle = vehicles.findByIdForUpdate(trip.getVehicle().getId()).orElseThrow();
        Driver driver = drivers.findByIdForUpdate(trip.getDriver().getId()).orElseThrow();
        if (at == null) {
            throw new BusinessRuleException("Give the actual start of the trip.");
        }
        TripTimeRules.ensureNotInTheFuture("actual start", at, clock.instant());
        TripTimeRules.ensureNotBeforeScheduledStart(trip.getScheduledStart(), at);
        ensureVehicleFree(vehicle);
        if (trips.existsByDriverIdAndStatusStatusAndIdNot(driver.getId(), TripState.IN_PROGRESS, trip.getId())) {
            throw new BusinessRuleException("The driver %s is on another trip in progress."
                    .formatted(driver.fullName()));
        }

        trip.setStatus(tripStatus(TripState.IN_PROGRESS));
        trip.setActualStart(at);
        reservations.startUsing(vehicle);
        // Waits for a payment being confirmed, so the bookings read next are the ones still unpaid after it
        bookings.lockByTripIdAndStatusIn(trip.getId(), List.of(BookingState.PENDING_PAYMENT));
        moveBookings(trip, BookingState.PENDING_PAYMENT, BookingState.EXPIRED);
        commands.unlockAfterCommit(vehicle, RoutePoint.stopsOf(trip));
        return TripAccess.toResponse(trip);
    }

    /** AC2: the trip ended at this time. The trip, then its vehicle, are locked while they change. */
    public CompanyTripResponse endTrip(UUID id, Instant at) {
        Trip trip = TripAccess.findOwnTripForUpdate(trips, id, TripAccess.operatorCompanyId(currentUser));
        if (trip.getStatus().getStatus() != TripState.IN_PROGRESS) {
            throw new BusinessRuleException("Only trips in progress can be ended; this one is "
                    + trip.getStatus().getStatus().name().toLowerCase().replace('_', ' ') + ".");
        }
        if (at == null) {
            throw new BusinessRuleException("Give the actual end of the trip.");
        }
        TripTimeRules.ensureNotInTheFuture("actual end", at, clock.instant());
        TripTimeRules.ensureEndAfterStart(trip.getActualStart(), at);

        trip.setStatus(tripStatus(TripState.COMPLETED));
        trip.setActualEnd(at);
        if (trip.getVehicle() != null) {
            Vehicle vehicle = vehicles.findByIdForUpdate(trip.getVehicle().getId()).orElseThrow();
            reservations.finishUsing(vehicle, trip.getId());
            commands.lockAfterCommit(vehicle);
        }
        moveBookings(trip, BookingState.CONFIRMED, BookingState.COMPLETED);
        return TripAccess.toResponse(trip);
    }

    private static void ensureVehicleFree(Vehicle vehicle) {
        VehicleState state = vehicle.getStatus() == null ? null : vehicle.getStatus().getStatus();
        if (!FREE.contains(state)) {
            throw new BusinessRuleException("The vehicle %s cannot start the trip: it is %s."
                    .formatted(vehicle.getCode(), state == null ? "without a state" : state.name()));
        }
    }

    private void moveBookings(Trip trip, BookingState from, BookingState to) {
        List<Booking> concerned = bookings.findByTripIdAndStatusStatusIn(trip.getId(), List.of(from));
        if (concerned.isEmpty()) {
            return;
        }
        BookingStatus status = bookingStatuses.findByStatus(to)
                .orElseThrow(() -> new IllegalStateException("The booking status " + to + " is missing."));
        concerned.forEach(booking -> booking.setStatus(status));
    }

    private TripStatus tripStatus(TripState state) {
        return tripStatuses.findByStatus(state)
                .orElseThrow(() -> new IllegalStateException("The trip status " + state + " is missing."));
    }
}
