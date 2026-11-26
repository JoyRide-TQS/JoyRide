package ua.tqs.joyride.service.tourist;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.tourist.BookingDetailsResponse;
import ua.tqs.joyride.dto.tourist.BookingRequest;
import ua.tqs.joyride.dto.tourist.BookingResponse;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.operator.RulesOfUse;
import ua.tqs.joyride.service.operator.RulesOfUseLookup;

/**
 * Booking seats on a trip (SCRUM-59). Rules: BR11 (never more seats than the trip has left), BR12 (no booking less
 * than the company's booking cutoff before departure), BR15 (an unpaid booking holds its seats for its company's
 * payment hold time, then expires; SCRUM-70) and BR33 (seat limit per person, by vehicle type). A tourist has at most one
 * unpaid booking per trip and adds seats to it instead of booking again; a paid booking does not change (the tourist
 * cancels it and books again). The booking code is created when the payment confirms the booking, not here.
 */
@Service
@Transactional
public class BookingService {

    private final TripRepository trips;
    private final BookingRepository bookings;
    private final BookingStatusRepository statuses;
    private final TouristRepository tourists;
    private final CurrentUserProvider currentUser;
    private final RulesOfUseLookup rules;
    private final Clock clock;

    @SuppressWarnings("java:S107") // the repositories, the current user, the companies' rules and the clock
    public BookingService(TripRepository trips, BookingRepository bookings, BookingStatusRepository statuses,
            TouristRepository tourists, CurrentUserProvider currentUser, RulesOfUseLookup rules, Clock clock) {
        this.trips = trips;
        this.bookings = bookings;
        this.statuses = statuses;
        this.tourists = tourists;
        this.currentUser = currentUser;
        this.rules = rules;
        this.clock = clock;
    }

    public BookingResponse book(BookingRequest request) {
        UUID touristId = touristId();
        Instant now = clock.instant();
        Trip trip = lockTrip(request.tripId());
        if (!TripSearchService.isOfferedToTourists(trip)) {
            throw tripNotFound(request.tripId());
        }
        ensureCanBook(trip, touristId, request.seats(), now);
        return toResponse(bookings.save(newBooking(trip, touristId, request.seats(), now)));
    }

    /** Adds seats to the tourist's unpaid booking: {@code seats} is the new total. The time to pay does not restart. */
    public BookingResponse addSeats(UUID bookingId, int seats) {
        UUID touristId = touristId();
        Instant now = clock.instant();
        Booking booking = findOwnBooking(bookingId, touristId);
        Trip trip = lockTrip(booking.getTrip().getId());

        if (booking.getStatus().getStatus() != BookingState.PENDING_PAYMENT) {
            throw new BusinessRuleException(
                    "Only unpaid bookings can get more seats; cancel this booking and book again.");
        }
        if (isOverdue(booking, now)) {
            throw new BusinessRuleException("This booking has expired: its time to pay is over.");
        }
        int added = seats - booking.getSeats();
        if (added <= 0) {
            throw new BusinessRuleException("Seats can only be added: ask for more than the "
                    + booking.getSeats() + " seats already booked.");
        }
        ensureBookable(trip, now);
        ensureSeatsAvailable(trip, touristId, added, now);

        booking.setSeats(seats);
        booking.setPrice(priceOf(trip, seats));
        return toResponse(booking);
    }

    /** The tourist's own booking; an unpaid booking whose time to pay is over is expired first (BR15). */
    public BookingResponse getBooking(UUID bookingId) {
        Booking booking = findOwnBooking(bookingId, touristId());
        if (booking.getStatus().getStatus() == BookingState.PENDING_PAYMENT && isOverdue(booking, clock.instant())) {
            booking.setStatus(status(BookingState.EXPIRED));
        }
        return toResponse(booking);
    }

    /**
     * The tourist's own bookings, newest first, optionally only those in one state (e.g. the cart: PENDING_PAYMENT).
     * An unpaid booking past its time to pay is listed as EXPIRED (BR15), even before the job marks it.
     */
    @Transactional(readOnly = true)
    public List<BookingDetailsResponse> listMine(BookingState status) {
        Instant now = clock.instant();
        return bookings.findAllOfTourist(touristId()).stream()
                .map(booking -> toDetails(booking, now))
                .filter(booking -> status == null || booking.status() == status)
                .toList();
    }

    /** BR15: expires every unpaid booking whose time to pay is over. Run regularly by a scheduled job. */
    public int expireUnpaidBookings() {
        return bookings.expireUnpaidPastDeadline(clock.instant());
    }

    // ----- Rules, also applied to each trip of an itinerary (ItineraryService) -----

    /**
     * The trip, locked until the end of the transaction, so seats are counted by one booking at a time (BR11).
     * Not found when it does not exist.
     */
    public Trip lockTrip(UUID tripId) {
        return trips.findByIdForUpdate(tripId).orElseThrow(() -> tripNotFound(tripId));
    }

    private static ResourceNotFoundException tripNotFound(UUID tripId) {
        return new ResourceNotFoundException("Trip " + tripId + " not found.");
    }

    /**
     * Whether the tourist can book these seats on the (locked) trip: BR12, one unpaid booking per trip, BR33 and
     * BR11; the reason is in the exception otherwise.
     */
    public void ensureCanBook(Trip trip, UUID touristId, int seats, Instant now) {
        ensureBookable(trip, now);
        if (bookings.existsUnpaid(trip.getId(), touristId, now)) {
            throw new BusinessRuleException(
                    "You already have an unpaid booking on this trip; add seats to it instead of booking again.");
        }
        ensureSeatsAvailable(trip, touristId, seats, now);
    }

    /** A new unpaid booking of these seats, not saved yet; its company's time to pay starts now (BR15). */
    public Booking newBooking(Trip trip, UUID touristId, int seats, Instant now) {
        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setTourist(tourists.getReferenceById(touristId));
        booking.setSeats(seats);
        booking.setPrice(priceOf(trip, seats));
        booking.setStatus(status(BookingState.PENDING_PAYMENT));
        booking.setCreatedAt(now);
        booking.setExpiresAt(now.plus(rulesOf(trip).paymentHold()));
        return booking;
    }

    /** Seats of the trip not held by bookings (BR11, BR15); never negative. */
    public int seatsLeft(Trip trip, Instant now) {
        return TripSearchService.seatsLeft(trip, bookings.seatsHeldOnTrip(trip.getId(), now));
    }

    /**
     * BR12: whether the trip can still be booked: scheduled, not started and leaving at its company's booking cutoff
     * from now or later.
     */
    public boolean isBookable(Trip trip, Instant now) {
        return isBookable(trip, now, rulesOf(trip).bookingCutoff());
    }

    /** BR12 with this booking cutoff. */
    public static boolean isBookable(Trip trip, Instant now, Duration cutoff) {
        return isRunAsScheduled(trip) && isBeforeCutoff(trip, now, cutoff);
    }

    /** BR12, with the reason when the trip cannot be booked. */
    public void ensureBookable(Trip trip, Instant now) {
        if (!isRunAsScheduled(trip)) {
            throw new BusinessRuleException("This trip can no longer be booked.");
        }
        Duration cutoff = rulesOf(trip).bookingCutoff();
        if (!isBeforeCutoff(trip, now, cutoff)) {
            throw new BusinessRuleException("Bookings close %d minutes before departure."
                    .formatted(cutoff.toMinutes()));
        }
    }

    /** Scheduled and not started: not cancelled, in progress or completed. */
    public static boolean isRunAsScheduled(Trip trip) {
        return trip.getStatus().getStatus() == TripState.SCHEDULED && trip.getActualStart() == null;
    }

    private static boolean isBeforeCutoff(Trip trip, Instant now, Duration cutoff) {
        return !trip.getScheduledStart().isBefore(now.plus(cutoff));
    }

    private RulesOfUse rulesOf(Trip trip) {
        return rules.rulesOf(trip.getCompany().getId());
    }

    /** BR33 (seats per person) and BR11 (seats left) for {@code added} more seats of this tourist. */
    public void ensureSeatsAvailable(Trip trip, UUID touristId, int added, Instant now) {
        VehicleCategory vehicleType = trip.getVehicle().getType().getType();
        int limit = vehicleType.maxSeatsPerPerson();
        int mine = bookings.seatsHeldOnTripByTourist(trip.getId(), touristId, now);
        if (mine + added > limit) {
            throw new BusinessRuleException("One person can hold at most %d seats on a %s trip.".formatted(
                    limit, vehicleType));
        }

        int left = seatsLeft(trip, now);
        if (left == 0) {
            throw new BusinessRuleException("No seats left on this trip.");
        }
        if (added > left) {
            throw new BusinessRuleException("Only %d %s left on this trip.".formatted(left,
                    left == 1 ? "seat" : "seats"));
        }
    }

    // ----- Helpers -----

    private UUID touristId() {
        return currentUser.currentUser().userId();
    }

    private Booking findOwnBooking(UUID bookingId, UUID touristId) {
        return bookings.findByIdAndTouristUserId(bookingId, touristId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking " + bookingId + " not found."));
    }

    /**
     * BR15: the booking's time to pay is over at {@code now} (if it is unpaid, it is EXPIRED, even before the expiry
     * job marks it). Its deadline is its own, set when it was made (SCRUM-70). Shared by every service that checks it
     * (payments, cancellations).
     */
    public static boolean isOverdue(Booking booking, Instant now) {
        return booking.getExpiresAt().isBefore(now);
    }

    private static BigDecimal priceOf(Trip trip, int seats) {
        return trip.getPrice().multiply(BigDecimal.valueOf(seats));
    }

    private BookingStatus status(BookingState state) {
        return statuses.findByStatus(state)
                .orElseThrow(() -> new IllegalStateException("Missing booking status " + state));
    }

    /** The state the tourist sees: an unpaid booking past its time to pay is EXPIRED (BR15). */
    private static BookingState stateAt(Booking booking, Instant now) {
        BookingState state = booking.getStatus().getStatus();
        return state == BookingState.PENDING_PAYMENT && isOverdue(booking, now) ? BookingState.EXPIRED : state;
    }

    private static BookingDetailsResponse toDetails(Booking booking, Instant now) {
        return new BookingDetailsResponse(booking.getId(), booking.getSeats(), booking.getPrice(),
                stateAt(booking, now), booking.getCreatedAt().plus(TIME_TO_PAY),
                booking.getItinerary() == null ? null : booking.getItinerary().getId(), tripDetails(booking.getTrip()));
    }

    /** What the web UI shows of a booked trip (the cart, the dashboard). */
    static BookingDetailsResponse.Trip tripDetails(Trip trip) {
        return new BookingDetailsResponse.Trip(trip.getId(), trip.getTitle(),
                trip.getCompany() == null ? null : trip.getCompany().getName(),
                trip.getVehicle() == null ? null : trip.getVehicle().getType().getType(),
                trip.getHub() == null ? null : trip.getHub().getName(),
                trip.getScheduledStart(), trip.getScheduledEnd(), trip.getPrice());
<<<<<<< HEAD
        return new BookingDetailsResponse(booking.getId(), booking.getSeats(), booking.getPrice(),
                stateAt(booking, now), booking.getExpiresAt(),
                booking.getItinerary() == null ? null : booking.getItinerary().getId(), tripDetails);
=======
>>>>>>> SCRUM-69-vehicles-todaystrips-tickets-dashboard
    }

    private static BookingResponse toResponse(Booking booking) {
        return new BookingResponse(booking.getId(), booking.getTrip().getId(), booking.getSeats(), booking.getPrice(),
                booking.getStatus().getStatus(), booking.getExpiresAt());
    }
}
