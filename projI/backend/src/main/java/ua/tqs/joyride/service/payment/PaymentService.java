package ua.tqs.joyride.service.payment;

import java.time.Clock;
import java.util.UUID;

import ua.tqs.joyride.dto.tourist.PaymentRequest;
import ua.tqs.joyride.dto.tourist.PaymentResponse;
import ua.tqs.joyride.repository.ItineraryRepository;
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.repository.payment.PaymentMethodRepository;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * Paying bookings online (SCRUM-62). The tourist starts a payment of a {@code PENDING_PAYMENT} booking, or of every
 * booking of an itinerary in one step (BR25), within its 15 minutes to pay (BR15). Stripe then reports the result
 * through its webhook: a booking is confirmed only after a successful payment, and a repeated report has no further
 * effect (BR24). A payment reported after the hold expired is rejected and refunded automatically.
 * <p>
 * Skeleton, so the unit tests compile: becomes a {@code @Service} when it is implemented, with the gateway adapters.
 */
public class PaymentService {

    private final PaymentRepository payments;
    private final PaymentAllocRepository allocations;
    private final BookingRepository bookings;
    private final BookingStatusRepository statuses;
    private final ItineraryRepository itineraries;
    private final PaymentMethodRepository methods;
    private final TouristRepository tourists;
    private final PaymentGatewayPort gateway;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    @SuppressWarnings({"java:S107", "unused"}) // the repositories of a payment and its bookings, the gateway and clock
    public PaymentService(PaymentRepository payments, PaymentAllocRepository allocations, BookingRepository bookings,
            BookingStatusRepository statuses, ItineraryRepository itineraries, PaymentMethodRepository methods,
            TouristRepository tourists, PaymentGatewayPort gateway, CurrentUserProvider currentUser, Clock clock) {
        this.payments = payments;
        this.allocations = allocations;
        this.bookings = bookings;
        this.statuses = statuses;
        this.itineraries = itineraries;
        this.methods = methods;
        this.tourists = tourists;
        this.gateway = gateway;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * Starts paying the tourist's own booking online. Refused when the booking is not waiting for payment or its
     * 15 minutes to pay are over (BR15), or the method is not an online one. A payment of the booking already
     * started (and not failed) is reused, so a second click never charges twice.
     */
    public PaymentResponse payBooking(UUID bookingId, PaymentRequest request) {
        throw new UnsupportedOperationException("SCRUM-62: not implemented yet");
    }

    /** Starts paying every booking of the tourist's own booked itinerary in one payment (BR25); all or nothing. */
    public PaymentResponse payItinerary(UUID itineraryId, PaymentRequest request) {
        throw new UnsupportedOperationException("SCRUM-62: not implemented yet");
    }

    /**
     * Stripe reports the payment succeeded. Its bookings become {@code CONFIRMED}, each with a code, and the amount
     * is split between the companies (BR25). Reported again, nothing changes (BR24). When a booking can no longer be
     * confirmed (its hold expired, BR15, or another payment already confirmed it), none is: the whole payment is
     * refunded. An unknown payment is ignored.
     */
    public void paymentConfirmed(UUID paymentId) {
        throw new UnsupportedOperationException("SCRUM-62: not implemented yet");
    }

    /** Stripe reports the payment failed: its bookings stay {@code PENDING_PAYMENT}, so the tourist can try again. */
    public void paymentFailed(UUID paymentId) {
        throw new UnsupportedOperationException("SCRUM-62: not implemented yet");
    }
}
