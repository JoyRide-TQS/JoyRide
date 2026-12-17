package ua.tqs.joyride.service.payment;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.tourist.PaymentDetailsResponse;
import ua.tqs.joyride.dto.tourist.PaymentRequest;
import ua.tqs.joyride.dto.tourist.PaymentResponse;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentChannel;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.tourist.ItineraryRepository;
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.repository.payment.PaymentMethodRepository;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.tourist.BookingService;

/**
 * Paying bookings online (SCRUM-62). The tourist starts a payment of a {@code PENDING_PAYMENT} booking, or of every
 * booking of an itinerary in one step (BR25), within its 15 minutes to pay (BR15). Stripe then reports the result
 * through its webhook: a booking is confirmed only after a successful payment, and a repeated report has no further
 * effect (BR24). A payment reported after the hold expired is rejected and refunded automatically. A confirmed
 * payment's receipt is emailed to the tourist (SCRUM-279).
 */
@Service
@Transactional
public class PaymentService {

    private static final Logger LOG = LoggerFactory.getLogger(PaymentService.class);

    /** Booking codes: letters and digits that cannot be mistaken for one another (no 0/O, 1/I/L). */
    private static final String CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final int CODE_LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PaymentRepository payments;
    private final PaymentAllocRepository allocations;
    private final BookingRepository bookings;
    private final BookingStatusRepository statuses;
    private final ItineraryRepository itineraries;
    private final PaymentMethodRepository methods;
    private final TouristRepository tourists;
    private final PaymentGatewayPort gateway;
    private final CurrentUserProvider currentUser;
    private final PaymentReceiptSender receipts;
    private final Clock clock;

    @SuppressWarnings("java:S107") // a payment's repositories, the gateway, the receipt email and the clock
    public PaymentService(PaymentRepository payments, PaymentAllocRepository allocations, BookingRepository bookings,
            BookingStatusRepository statuses, ItineraryRepository itineraries, PaymentMethodRepository methods,
            TouristRepository tourists, PaymentGatewayPort gateway, CurrentUserProvider currentUser,
            PaymentReceiptSender receipts, Clock clock) {
        this.payments = payments;
        this.allocations = allocations;
        this.bookings = bookings;
        this.statuses = statuses;
        this.itineraries = itineraries;
        this.methods = methods;
        this.tourists = tourists;
        this.gateway = gateway;
        this.currentUser = currentUser;
        this.receipts = receipts;
        this.clock = clock;
    }

    /**
     * Starts paying the tourist's own booking online. Refused when the booking is not waiting for payment or its
     * 15 minutes to pay are over (BR15), or the method is not an online one. A payment of the booking already
     * started (and not failed) is reused, so a second click never charges twice. A refusal does not roll back:
     * a booking found past its hold stays EXPIRED (nothing else is written before the checks pass).
     */
    @Transactional(noRollbackFor = BusinessRuleException.class)
    public PaymentResponse payBooking(UUID bookingId, PaymentRequest request) {
        ensureOnline(request.method());
        UUID touristId = touristId();
        Booking booking = bookings.findByIdAndTouristUserId(bookingId, touristId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking " + bookingId + " not found."));
        return pay(List.of(booking), request.method(), touristId);
    }

    /** Starts paying every booking of the tourist's own booked itinerary in one payment (BR25); all or nothing. */
    @Transactional(noRollbackFor = BusinessRuleException.class)
    public PaymentResponse payItinerary(UUID itineraryId, PaymentRequest request) {
        ensureOnline(request.method());
        UUID touristId = touristId();
        Itinerary itinerary = itineraries.findByIdAndUserId(itineraryId, touristId)
                .orElseThrow(() -> new ResourceNotFoundException("Itinerary " + itineraryId + " not found."));
        if (itinerary.getStatus() != ItineraryState.BOOKED) {
            throw new BusinessRuleException("Book the itinerary before paying it.");
        }
        List<Booking> itsBookings = notCancelled(bookings.findByItineraryIdAndTouristUserId(itineraryId, touristId));
        if (itsBookings.isEmpty()) {
            throw new BusinessRuleException("This itinerary has no bookings to pay.");
        }
        return pay(itsBookings, request.method(), touristId);
    }

    /**
     * Starts paying the tourist's cart in one payment: bookings of single trips and whole itineraries (an itinerary
     * is paid whole, BR25: all its bookings or none). The same rules as for one booking apply to each of them.
     * Refused when any booking is not the tourist's (not found), not waiting for payment or past its 15 minutes to
     * pay (BR15).
     */
    @Transactional(noRollbackFor = BusinessRuleException.class)
    public PaymentResponse payBookings(List<UUID> bookingIds, PaymentMethodType method) {
        ensureOnline(method);
        UUID touristId = touristId();
        List<UUID> ids = bookingIds.stream().distinct().toList();
        List<Booking> mine = bookings.findByIdInAndTouristUserId(ids, touristId);
        if (mine.size() != ids.size()) {
            throw new ResourceNotFoundException("Some of these bookings were not found among yours.");
        }
        ensureWholeItineraries(mine, touristId);
        List<Booking> inRequestOrder = ids.stream()
                .map(id -> mine.stream().filter(booking -> booking.getId().equals(id)).findFirst().orElseThrow())
                .toList();
        return pay(inRequestOrder, method, touristId);
    }

    /** The tourist's own payment, with the bookings it pays in chronological order of their trips. */
    @Transactional(readOnly = true)
    public PaymentDetailsResponse getPayment(UUID paymentId) {
        Payment payment = payments.findByIdAndTouristUserId(paymentId, touristId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment " + paymentId + " not found."));
        return PaymentDetailsResponse.from(payment);
    }

    /**
     * Stripe reports the payment succeeded. Its bookings become {@code CONFIRMED}, each with a code, and the amount
     * is split between the companies (BR25). Reported again, nothing changes (BR24). When a booking can no longer be
     * confirmed (its hold expired, BR15, or its trip started, SCRUM-446; another payment already confirmed it; the
     * tourist cancelled it while paying, SCRUM-61; or they added seats to it, so the amount is no longer its price,
     * SCRUM-445), none is: the whole payment is refunded. An unknown payment is ignored.
     */
    public void paymentConfirmed(UUID paymentId) {
        Optional<Payment> found = payments.findByIdForUpdate(paymentId);
        if (found.isEmpty()) {
            LOG.warn("Stripe reported a successful payment {} that does not exist; ignored", paymentId);
            return;
        }
        Payment payment = found.get();
        if (payment.getStatus() == PaymentStatus.SUCCEEDED || payment.getStatus() == PaymentStatus.REFUNDED) {
            return;
        }
        // Read the bookings afresh, locked: one the tourist cancelled meanwhile is seen as CANCELLED (SCRUM-61).
        bookings.lockAllOfPayment(paymentId);
        Instant now = clock.instant();
        if (isOfCurrentPrices(payment)
                && payment.getBookings().stream().allMatch(booking -> isWaitingForPayment(booking, now))) {
            confirm(payment, now);
        } else {
            reject(payment, now);
        }
    }

    /** Stripe reports the payment failed: its bookings stay {@code PENDING_PAYMENT}, so the tourist can try again. */
    public void paymentFailed(UUID paymentId) {
        Optional<Payment> found = payments.findByIdForUpdate(paymentId);
        if (found.isEmpty()) {
            LOG.warn("Stripe reported a failed payment {} that does not exist; ignored", paymentId);
            return;
        }
        Payment payment = found.get();
        if (payment.getStatus() == PaymentStatus.PENDING) {
            payment.setStatus(PaymentStatus.FAILED);
        }
    }

    // ----- Starting a payment -----

    private PaymentResponse pay(List<Booking> paid, PaymentMethodType method, UUID touristId) {
        Instant now = clock.instant();
        for (Booking booking : paid) {
            ensureCanBePaid(booking, now);
        }
        Optional<Payment> started = startedPaymentOf(paid);
        if (started.isPresent()) {
            return charge(started.get());
        }
        Payment payment = new Payment();
        payment.setMethod(methods.findByMethod(method)
                .orElseThrow(() -> new IllegalStateException("Missing payment method " + method)));
        payment.setAmount(totalOf(paid));
        payment.setTourist(tourists.getReferenceById(touristId));
        payment.setStatus(PaymentStatus.PENDING);
        payment.setCreatedAt(now);
        payment.getBookings().addAll(paid);
        return charge(payments.save(payment));
    }

    /**
     * Asks the gateway to charge the payment. The idempotency key is the payment, so asking again for a payment
     * already started returns the same charge.
     */
    private PaymentResponse charge(Payment payment) {
        PaymentGatewayPort.GatewayCharge charge = gateway.charge(payment.getAmount(), payment.getId().toString(),
                payment.getId());
        payment.setExternalId(charge.externalId());
        return new PaymentResponse(payment.getId(), payment.getAmount(), payment.getStatus(), charge.clientSecret());
    }

    /** BR25: an itinerary is paid in one step, so a payment has all the bookings of each of its itineraries. */
    private void ensureWholeItineraries(List<Booking> paid, UUID touristId) {
        Set<UUID> itineraryIds = paid.stream()
                .map(Booking::getItinerary)
                .filter(Objects::nonNull)
                .map(Itinerary::getId)
                .collect(Collectors.toSet());
        for (UUID itineraryId : itineraryIds) {
            if (!paid.containsAll(notCancelled(bookings.findByItineraryIdAndTouristUserId(itineraryId, touristId)))) {
                throw new BusinessRuleException("An itinerary is paid in one step: pay all of its trips together.");
            }
        }
    }

    /** The trips of an itinerary the tourist did not cancel one by one (SCRUM-61): they are paid together. */
    private static List<Booking> notCancelled(List<Booking> itsBookings) {
        return itsBookings.stream()
                .filter(booking -> booking.getStatus().getStatus() != BookingState.CANCELLED)
                .toList();
    }

    /** A payment of exactly these bookings, at their current prices, still waiting for Stripe. */
    private Optional<Payment> startedPaymentOf(List<Booking> paid) {
        return payments.findByBookingsIdAndStatus(paid.get(0).getId(), PaymentStatus.PENDING).stream()
                .filter(payment -> payment.getBookings().size() == paid.size()
                        && payment.getBookings().containsAll(paid) && isOfCurrentPrices(payment))
                .findFirst();
    }

    /** Only an unpaid booking within its 15 minutes to pay (BR15); one past them is marked EXPIRED. */
    private void ensureCanBePaid(Booking booking, Instant now) {
        BookingState state = booking.getStatus().getStatus();
        if (state != BookingState.PENDING_PAYMENT) {
            throw new BusinessRuleException("This booking is " + state + ": it is not waiting for payment.");
        }
        if (BookingService.isOverdue(booking, now)) {
            booking.setStatus(status(BookingState.EXPIRED));
            throw new BusinessRuleException("This booking has expired: its 15 minutes to pay are over.");
        }
    }

    private static void ensureOnline(PaymentMethodType method) {
        if (method.getChannel() != PaymentChannel.ONLINE) {
            throw new BusinessRuleException("Only an online method (CARD or MB_WAY) can pay online.");
        }
    }

    // ----- Stripe's report -----

    private void confirm(Payment payment, Instant now) {
        for (Booking booking : payment.getBookings()) {
            booking.setStatus(status(BookingState.CONFIRMED));
            booking.setCode(newBookingCode());
        }
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setConfirmedAt(now);
        allocations.saveAll(PaymentSplit.allocate(payment, payment.getBookings()));
        receipts.sendAfterCommit(payment);
    }

    /** The money is given back whole; bookings past their time to pay are marked EXPIRED (BR15). */
    private void reject(Payment payment, Instant now) {
        for (Booking booking : payment.getBookings()) {
            if (booking.getStatus().getStatus() == BookingState.PENDING_PAYMENT
                    && BookingService.isOverdue(booking, now)) {
                booking.setStatus(status(BookingState.EXPIRED));
            }
        }
        gateway.refund(payment.getExternalId(), payment.getAmount(), "refund-" + payment.getId());
        payment.setStatus(PaymentStatus.REFUNDED);
        LOG.info("Payment {} arrived when its bookings could no longer be confirmed; refunded", payment.getId());
    }

    private static boolean isWaitingForPayment(Booking booking, Instant now) {
        return booking.getStatus().getStatus() == BookingState.PENDING_PAYMENT
                && !BookingService.isOverdue(booking, now);
    }

    // ----- Helpers -----

    /** Whether the payment's amount is still the total of its bookings: adding seats changes a booking's price. */
    private static boolean isOfCurrentPrices(Payment payment) {
        return payment.getAmount().compareTo(totalOf(payment.getBookings())) == 0;
    }

    private static BigDecimal totalOf(Collection<Booking> bookings) {
        return bookings.stream().map(Booking::getPrice).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String newBookingCode() {
        StringBuilder code = new StringBuilder("BK-");
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }

    private UUID touristId() {
        return currentUser.currentUser().userId();
    }

    private BookingStatus status(BookingState state) {
        return statuses.findByStatus(state)
                .orElseThrow(() -> new IllegalStateException("Missing booking status " + state));
    }
}
