package ua.tqs.joyride.service.tourist;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.tourist.CancellationResponse;
import ua.tqs.joyride.dto.tourist.CancellationResponse.CancelledBooking;
import ua.tqs.joyride.entity.Itinerary;
import ua.tqs.joyride.entity.ItineraryState;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.payment.Refund;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.ItineraryRepository;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.payment.RefundRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.payment.PaymentGatewayPort;

/**
 * Cancelling bookings (SCRUM-61): a tourist cancels a booking of a single trip, one trip of an itinerary, or a whole
 * itinerary. An unpaid booking is cancelled with no refund and its seats are released; a paid one is refunded by
 * {@link RefundPolicy} (BR16, BR27) to the card that paid. A booking already cancelled, completed or expired, or whose
 * trip already started, cannot be cancelled.
 * <p>
 * The bookings are locked while they are cancelled, and so is the payment while its refunds are added up, so a
 * booking is refunded once and a payment never gives back more than it took. The refund is asked of the gateway with
 * the booking as idempotency key: if the transaction fails after it, cancelling again does not refund twice.
 */
@Service
@Transactional
public class CancellationService {

    private static final Logger LOG = LoggerFactory.getLogger(CancellationService.class);
    private static final BigDecimal NO_REFUND = BigDecimal.ZERO.setScale(2);

    private final BookingRepository bookings;
    private final BookingStatusRepository statuses;
    private final ItineraryRepository itineraries;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final PaymentGatewayPort gateway;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    @SuppressWarnings("java:S107") // the repositories of a booking, its payment and refunds, the gateway and the clock
    public CancellationService(BookingRepository bookings, BookingStatusRepository statuses,
            ItineraryRepository itineraries, PaymentRepository payments, RefundRepository refunds,
            PaymentGatewayPort gateway, CurrentUserProvider currentUser, Clock clock) {
        this.bookings = bookings;
        this.statuses = statuses;
        this.itineraries = itineraries;
        this.payments = payments;
        this.refunds = refunds;
        this.gateway = gateway;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * Cancels the tourist's own booking: of a single trip, or one trip of an itinerary (the itinerary's other trips
     * are kept; once none is left, the itinerary is {@code CANCELLED}).
     */
    public CancellationResponse cancelBooking(UUID bookingId) {
        UUID touristId = touristId();
        Booking booking = bookings.lockByIdAndTourist(bookingId, touristId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking " + bookingId + " not found."));
        Instant now = clock.instant();
        CancelledBooking cancelled = cancel(booking, now);

        Itinerary itinerary = booking.getItinerary();
        if (itinerary != null && bookings.findByItineraryIdAndTouristUserId(itinerary.getId(), touristId).stream()
                .noneMatch(other -> isActive(other, now))) {
            itinerary.setStatus(ItineraryState.CANCELLED);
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
        if (state == BookingState.PENDING_PAYMENT && isOverdue(booking, now)) {
            throw new BusinessRuleException("This booking has expired: its 15 minutes to pay are over.");
        }
        if (state != BookingState.PENDING_PAYMENT && state != BookingState.CONFIRMED) {
            throw new BusinessRuleException("This booking is " + state + ": it can no longer be cancelled.");
        }
        int percent = RefundPolicy.percentFor(booking.getTrip().getScheduledStart(), now);

        CancelledBooking cancelled = state == BookingState.CONFIRMED
                ? refund(booking, percent, now)
                : new CancelledBooking(booking.getId(), BookingState.CANCELLED, 0, NO_REFUND);
        booking.setStatus(status(BookingState.CANCELLED));
        return cancelled;
    }

    /**
     * Gives back {@code percent} of the paid booking's price to the payment that paid it (BR16), within what is left
     * of that payment (BR27). A payment given back whole is {@code REFUNDED}.
     */
    private CancelledBooking refund(Booking booking, int percent, Instant now) {
        Optional<Payment> paidWith = payments.lockSucceededOfBooking(booking.getId());
        if (paidWith.isEmpty()) {
            LOG.warn("Booking {} is CONFIRMED but no online payment paid it; cancelled with no refund",
                    booking.getId());
            return new CancelledBooking(booking.getId(), BookingState.CANCELLED, 0, NO_REFUND);
        }
        BigDecimal amount = RefundPolicy.amount(booking.getPrice(), percent);
        if (amount.signum() == 0) {
            return new CancelledBooking(booking.getId(), BookingState.CANCELLED, percent, amount);
        }

        Payment payment = paidWith.get();
        BigDecimal alreadyRefunded = refunds.refundedOfPayment(payment.getId());
        RefundPolicy.ensureWithinPaid(payment.getAmount(), alreadyRefunded, amount);
        gateway.refund(payment.getExternalId(), amount, "cancel-" + booking.getId());

        Refund refund = new Refund();
        refund.setPayment(payment);
        refund.setBooking(booking);
        refund.setAmount(amount);
        refund.setPercent(percent);
        refund.setCreatedAt(now);
        refunds.save(refund);
        if (alreadyRefunded.add(amount).compareTo(payment.getAmount()) == 0) {
            payment.setStatus(PaymentStatus.REFUNDED);
        }
        return new CancelledBooking(booking.getId(), BookingState.CANCELLED, percent, amount);
    }

    // ----- Helpers -----

    /** Paid, or unpaid and still within its 15 minutes to pay (BR15): it holds seats and can be cancelled. */
    private static boolean isActive(Booking booking, Instant now) {
        BookingState state = booking.getStatus().getStatus();
        return state == BookingState.CONFIRMED
                || (state == BookingState.PENDING_PAYMENT && !isOverdue(booking, now));
    }

    /** The trip is over, or an active booking's trip started. */
    private static boolean isUnderWay(Booking booking, Instant now) {
        return booking.getStatus().getStatus() == BookingState.COMPLETED
                || (isActive(booking, now) && !now.isBefore(booking.getTrip().getScheduledStart()));
    }

    private static boolean isOverdue(Booking booking, Instant now) {
        return booking.getCreatedAt().isBefore(now.minus(BookingService.TIME_TO_PAY));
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
