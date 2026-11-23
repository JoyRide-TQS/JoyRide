package ua.tqs.joyride.service.tourist;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.tourist.CancellationResponse;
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
 */
@Service
@Transactional
public class CancellationService {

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

    /** Cancels the tourist's own booking: of a single trip, or one trip of an itinerary. */
    public CancellationResponse cancelBooking(UUID bookingId) {
        throw new UnsupportedOperationException("SCRUM-61: not implemented yet");
    }

    /** Cancels every booking of the tourist's own booked itinerary that is still active; each by its own BR16 time. */
    public CancellationResponse cancelItinerary(UUID itineraryId) {
        throw new UnsupportedOperationException("SCRUM-61: not implemented yet");
    }
}
