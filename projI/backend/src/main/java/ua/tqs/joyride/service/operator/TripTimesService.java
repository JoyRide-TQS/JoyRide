package ua.tqs.joyride.service.operator;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.dto.operator.TripTimesRequest;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.NotificationService;

/**
 * Correcting the actual start and end of a trip of the operator's company (SCRUM-57): the start of a trip in progress
 * (AC3), the start, the end or both of a trip completed less than 24 hours ago (AC4); the trip keeps its state. A time
 * is never in the future (AC5), a start never before the scheduled start (agreed with the PO), and the end comes after
 * the start. Scheduled and cancelled trips have no times to correct (AC7); only the company's own trips (AC8, BR3).
 * The tourists who booked the trip are told of the new times (agreed with the PO).
 */
@Service
@Transactional
public class TripTimesService {

    /** The bookings told of a correction: paid ones, of a trip in progress or completed. */
    private static final List<BookingState> BOOKED = List.of(BookingState.CONFIRMED, BookingState.COMPLETED);

    private final TripRepository trips;
    private final BookingRepository bookings;
    private final NotificationService notifications;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    public TripTimesService(TripRepository trips, BookingRepository bookings, NotificationService notifications,
            CurrentUserProvider currentUser, Clock clock) {
        this.trips = trips;
        this.bookings = bookings;
        this.notifications = notifications;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    public CompanyTripResponse correctTimes(UUID id, TripTimesRequest request) {
        Trip trip = TripAccess.findOwnTripForUpdate(trips, id, TripAccess.operatorCompanyId(currentUser));
        TripState state = trip.getStatus().getStatus();
        Instant now = clock.instant();
        ensureCorrectable(trip, state, request, now);

        Instant start = request.actualStart() == null ? trip.getActualStart() : request.actualStart();
        Instant end = request.actualEnd() == null ? trip.getActualEnd() : request.actualEnd();
        if (request.actualStart() != null) {
            TripTimeRules.ensureNotInTheFuture("actual start", start, now);
            TripTimeRules.ensureNotBeforeScheduledStart(trip.getScheduledStart(), start);
        }
        if (request.actualEnd() != null) {
            TripTimeRules.ensureNotInTheFuture("actual end", end, now);
        }
        if (end != null) {
            TripTimeRules.ensureEndAfterStart(start, end);
        }

        boolean changed = !Objects.equals(start, trip.getActualStart()) || !Objects.equals(end, trip.getActualEnd());
        trip.setActualStart(start);
        trip.setActualEnd(end);
        if (changed) {
            tellTheTourists(trip);
        }
        return TripAccess.toResponse(trip);
    }

    /** AC7, AC3, AC6: which trips, and which of their times, can still be corrected. */
    private static void ensureCorrectable(Trip trip, TripState state, TripTimesRequest request, Instant now) {
        if (state != TripState.IN_PROGRESS && state != TripState.COMPLETED) {
            throw new BusinessRuleException("Only the times of trips in progress or completed can be corrected; "
                    + "this one is " + state.name().toLowerCase() + ".");
        }
        if (request.actualStart() == null && request.actualEnd() == null) {
            throw new BusinessRuleException("Give the actual start, the actual end or both.");
        }
        if (state == TripState.IN_PROGRESS && request.actualEnd() != null) {
            throw new BusinessRuleException("The trip is still in progress, so it has no end to correct; end the "
                    + "trip instead.");
        }
        if (state == TripState.COMPLETED) {
            TripTimeRules.ensureCorrectionPeriodOpen(trip.getActualEnd(), now);
        }
    }

    private void tellTheTourists(Trip trip) {
        String message = TripNotices.timesCorrected(trip);
        for (Booking booking : bookings.findByTripIdAndStatusStatusIn(trip.getId(), BOOKED)) {
            notifications.notifyTourist(booking, NotificationType.TRIP_TIMES_CORRECTED, message);
        }
    }
}
