package ua.tqs.joyride.service.operator;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.dto.operator.TripRequest;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.NotificationService;

/**
 * Changing a trip of the operator's company (SCRUM-55). The trip stays SCHEDULED (AC1); its capacity never drops below
 * the seats booked (AC2); the bookings keep their price (AC3). A new schedule keeps the bookings, lets their tourists
 * cancel with a full refund and tells them (AC4), and must leave the assigned vehicle and driver free (AC5). An
 * assigned vehicle and driver must still fit the changed trip, as when they were assigned (SCRUM-56 AC4, AC5, AC7,
 * agreed with the PO). Only the company's own (AC11) scheduled (AC10) trips change.
 */
@Service
@Transactional
public class TripChangeService {

    /** The bookings a change concerns: unpaid ones and paid ones. */
    static final List<BookingState> ACTIVE_BOOKINGS = List.of(BookingState.PENDING_PAYMENT, BookingState.CONFIRMED);

    private final TripRepository trips;
    private final HubRepository hubs;
    private final BookingRepository bookings;
    private final NotificationService notifications;
    private final CurrentUserProvider currentUser;
    private final RulesOfUseLookup rules;
    private final Clock clock;

    @SuppressWarnings("java:S107") // the repositories, notifications, the current user, the rules and the clock
    public TripChangeService(TripRepository trips, HubRepository hubs, BookingRepository bookings,
            NotificationService notifications, CurrentUserProvider currentUser, RulesOfUseLookup rules, Clock clock) {
        this.trips = trips;
        this.hubs = hubs;
        this.bookings = bookings;
        this.notifications = notifications;
        this.currentUser = currentUser;
        this.rules = rules;
        this.clock = clock;
    }

    public CompanyTripResponse changeTrip(UUID id, TripRequest request) {
        UUID companyId = TripAccess.operatorCompanyId(currentUser);
        Trip trip = TripAccess.findOwnTrip(trips, id, companyId);
        TripAccess.ensureScheduled(trip, "changed");
        Instant now = clock.instant();
        Instant start = request.scheduledStart();
        Instant end = request.scheduledEnd();
        boolean rescheduled = !start.equals(trip.getScheduledStart()) || !end.equals(trip.getScheduledEnd());

        TripAccess.ensureEndAfterStart(start, end);
        if (rescheduled) {
            TripAccess.ensureNotInThePast(start, now);
        }
        Hub hub = TripAccess.findOwnHub(hubs, request.hubId(), companyId);
        ensureCapacityFitsBookings(trip, request.capacity(), now);
        TripAssignmentRules.changeProblem(trip, hub, request.capacity(), end).ifPresent(problem -> {
            throw new BusinessRuleException(problem);
        });
        RulesOfUse companyRules = rules.rulesOf(companyId);
        if (rescheduled || !hub.getId().equals(trip.getHub().getId())) {
            // SCRUM-70: a new schedule or departure hub meets the rules of use; other changes keep the trip's own
            TripAccess.ensureFitsRulesOfUse(start, end, hub, companyRules);
        }
        if (rescheduled) {
            ensureVehicleAndDriverFree(trip, start, end, companyRules.turnaroundGap());
        }

        trip.setTitle(request.title().strip());
        trip.setHub(hub);
        trip.setRoute(TripRoute.toJson(request.route()));
        trip.setScheduledStart(start);
        trip.setScheduledEnd(end);
        trip.setCapacity(request.capacity());
        trip.setPrice(request.pricePerSeat());
        if (rescheduled) {
            tellTheBookings(trip, now);
        }
        return TripAccess.toResponse(trip);
    }

    /** AC2: the seats already booked (paid, or unpaid within their time to pay) must still fit. */
    private void ensureCapacityFitsBookings(Trip trip, int capacity, Instant now) {
        int booked = bookings.seatsHeldOnTrip(trip.getId(), now);
        if (capacity < booked) {
            throw new BusinessRuleException(
                    "The capacity cannot be lower than the %d seats already booked.".formatted(booked));
        }
    }

    /**
     * AC5: the assigned vehicle and driver have no other trip in the new time slot, nor within the company's
     * turnaround gap of it (BR8, SCRUM-70).
     */
    private void ensureVehicleAndDriverFree(Trip trip, Instant start, Instant end, Duration gap) {
        Instant from = start.minus(gap);
        Instant until = end.plus(gap);
        if (trip.getVehicle() != null) {
            List<Trip> clashes = trips.findClashesOfVehicle(trip.getVehicle().getId(), trip.getId(), from, until);
            if (!clashes.isEmpty()) {
                throw unavailable("vehicle " + trip.getVehicle().getCode(), clashes.getFirst());
            }
        }
        Driver driver = trip.getDriver();
        if (driver != null) {
            List<Trip> clashes = trips.findClashesOfDriver(driver.getId(), trip.getId(), from, until);
            if (!clashes.isEmpty()) {
                throw unavailable("driver " + driver.getFname() + " " + driver.getLname(), clashes.getFirst());
            }
        }
    }

    private static BusinessRuleException unavailable(String who, Trip clash) {
        return new BusinessRuleException("The %s is not available at that time: they are on the trip \"%s\"."
                .formatted(who, clash.getTitle()));
    }

    /** AC4: the bookings stay as they are, may now be cancelled with a full refund, and their tourists are told. */
    private void tellTheBookings(Trip trip, Instant now) {
        String message = TripNotices.rescheduled(trip);
        for (Booking booking : bookings.findByTripIdAndStatusStatusIn(trip.getId(), ACTIVE_BOOKINGS)) {
            booking.setRescheduledAt(now);
            notifications.notifyTourist(booking, NotificationType.TRIP_RESCHEDULED, message);
        }
    }
}
