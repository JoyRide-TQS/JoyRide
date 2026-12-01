package ua.tqs.joyride.service.tourist;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.tourist.CancellationResponse;
import ua.tqs.joyride.dto.tourist.CancellationResponse.CancelledBooking;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.tourist.ItineraryRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.payment.BookingRefunds;

/**
 * Cancelling bookings (SCRUM-61): a tourist cancels a booking of a single trip, one trip of an itinerary, or a whole
 * itinerary. An unpaid booking is cancelled with no refund and its seats are released; a paid one is refunded by
 * {@link RefundPolicy} (BR16, BR27; in full when the operator rescheduled its trip, SCRUM-55 AC4) to the card that
 * paid, through {@link BookingRefunds}. A booking already cancelled, completed or expired, or whose trip already
 * started, cannot be cancelled.
 * <p>
 * The bookings are locked while they are cancelled (for a trip of an itinerary, all the itinerary's bookings, so two
 * of its trips cancelled at once still leave it CANCELLED when none is left), and so is the payment while its refunds
 * are added up, so a booking is refunded once and a payment never gives back more than it took.
 */
@Service
@Transactional
public class CancellationService {

    private static final BigDecimal NO_REFUND = BigDecimal.ZERO.setScale(2);

    private final BookingRepository bookings;
    private final BookingStatusRepository statuses;
    private final ItineraryRepository itineraries;
    private final BookingRefunds refunds;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    public CancellationService(BookingRepository bookings, BookingStatusRepository statuses,
            ItineraryRepository itineraries, BookingRefunds refunds, CurrentUserProvider currentUser, Clock clock) {
        this.bookings = bookings;
        this.statuses = statuses;
        this.itineraries = itineraries;
        this.refunds = refunds;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * Cancels the tourist's own booking: of a single trip, or one trip of an itinerary (the itinerary's other trips
     * are kept; once all of them are cancelled or expired, the itinerary is {@code CANCELLED}).
     */
    public CancellationResponse cancelBooking(UUID bookingId) {
        UUID touristId = touristId();
        Optional<UUID> itineraryId = bookings.itineraryOf(bookingId, touristId);
        List<Booking> locked = itineraryId.isPresent()
                ? bookings.lockAllOfItinerary(itineraryId.get(), touristId)
                : bookings.lockByIdAndTourist(bookingId, touristId).stream().toList();
        Booking booking = locked.stream()
                .filter(candidate -> candidate.getId().equals(bookingId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Booking " + bookingId + " not found."));
        Instant now = clock.instant();
        CancelledBooking cancelled = cancel(booking, now);

        if (itineraryId.isPresent() && locked.stream().allMatch(other -> isCancelledOrExpired(other, now))) {
            booking.getItinerary().setStatus(ItineraryState.CANCELLED);
        }
        return response(List.of(cancelled));
    }

    /**
     * Cancels every booking of the tourist's own booked itinerary that is still active (not cancelled or expired),
     * each refunded by its own time before the trip (BR16); the itinerary becomes {@code CANCELLED}. Refused once the
     * itinerary is under way (one of its trips started or is over): its trips still ahead are cancelled one by one.
     */
    public CancellationResponse cancelItinerary(UUID itineraryId) {
        UUID touristId = touristId();
        Itinerary itinerary = itineraries.findByIdAndUserId(itineraryId, touristId)
                .orElseThrow(() -> new ResourceNotFoundException("Itinerary " + itineraryId + " not found."));
        if (itinerary.getStatus() != ItineraryState.BOOKED) {
            throw new BusinessRuleException("This itinerary is " + itinerary.getStatus()
                    + ": only a booked itinerary can be cancelled (a draft is discarded).");
        }
        Instant now = clock.instant();
        List<Booking> itsBookings = bookings.lockAllOfItinerary(itineraryId, touristId);
        if (itsBookings.stream().anyMatch(booking -> isUnderWay(booking, now))) {
            throw new BusinessRuleException(
                    "This itinerary is under way: cancel the trips that have not started one by one.");
        }
        List<Booking> active = itsBookings.stream()
                .filter(booking -> isActive(booking, now))
                .sorted(Comparator.comparing(booking -> booking.getTrip().getScheduledStart()))
                .toList();
        if (active.isEmpty()) {
            throw new BusinessRuleException("This itinerary has no trips left to cancel.");
        }
        List<CancelledBooking> cancelled = active.stream().map(booking -> cancel(booking, now)).toList();
        itinerary.setStatus(ItineraryState.CANCELLED);
        return response(cancelled);
    }

    // ----- Cancelling one booking -----

    /** Checks the booking can be cancelled, gives back what BR16 says, and only then marks it CANCELLED. */
    private CancelledBooking cancel(Booking booking, Instant now) {
        BookingState state = booking.getStatus().getStatus();
        if (state == BookingState.PENDING_PAYMENT && BookingService.isOverdue(booking, now)) {
            throw new BusinessRuleException("This booking has expired: its 15 minutes to pay are over.");
        }
        if (state != BookingState.PENDING_PAYMENT && state != BookingState.CONFIRMED) {
            throw new BusinessRuleException("This booking is " + state + ": it can no longer be cancelled.");
        }
        int percent = RefundPolicy.percentFor(booking.getTrip().getScheduledStart(), now,
                booking.getRescheduledAt() != null);

        // Only a booking paid online gets money back; nothing given back is reported as 0%
        BigDecimal refunded = state == BookingState.CONFIRMED ? refunds.refund(booking, percent) : NO_REFUND;
        booking.setStatus(status(BookingState.CANCELLED));
        return new CancelledBooking(booking.getId(), BookingState.CANCELLED, refunded.signum() == 0 ? 0 : percent,
                refunded);
    }

    // ----- Helpers -----

    /**
     * Paid, or unpaid and still within its 15 minutes to pay (BR15): it holds seats and can be cancelled. Shared with
     * the dashboard ({@link DashboardRules}), so it offers to cancel exactly what this service accepts.
     */
    static boolean isActive(Booking booking, Instant now) {
        BookingState state = booking.getStatus().getStatus();
        return state == BookingState.CONFIRMED
                || (state == BookingState.PENDING_PAYMENT && !BookingService.isOverdue(booking, now));
    }

    /** Nothing left to cancel: cancelled, or never paid and past its 15 minutes to pay (BR15). */
    private static boolean isCancelledOrExpired(Booking booking, Instant now) {
        BookingState state = booking.getStatus().getStatus();
        return state == BookingState.CANCELLED || state == BookingState.EXPIRED
                || (state == BookingState.PENDING_PAYMENT && BookingService.isOverdue(booking, now));
    }

    /** The trip is over, or an active booking's trip started. Shared with the dashboard ({@link DashboardRules}). */
    static boolean isUnderWay(Booking booking, Instant now) {
        return booking.getStatus().getStatus() == BookingState.COMPLETED
                || (isActive(booking, now) && !now.isBefore(booking.getTrip().getScheduledStart()));
    }

    private static CancellationResponse response(List<CancelledBooking> cancelled) {
        BigDecimal total = cancelled.stream().map(CancelledBooking::refundAmount)
                .reduce(NO_REFUND, BigDecimal::add);
        return new CancellationResponse(cancelled, total);
    }

    private UUID touristId() {
        return currentUser.currentUser().userId();
    }

    private BookingStatus status(BookingState state) {
        return statuses.findByStatus(state)
                .orElseThrow(() -> new IllegalStateException("Missing booking status " + state));
    }
}
