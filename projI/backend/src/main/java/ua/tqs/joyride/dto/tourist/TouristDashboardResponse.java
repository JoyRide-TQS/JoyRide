package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.tourist.ItineraryState;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.payment.RefundStatus;
import ua.tqs.joyride.entity.tourist.BookingState;

/**
 * The tourist's dashboard (SCRUM-68): their paid bookings, and the history of what they paid and got back.
 */
public record TouristDashboardResponse(Bookings bookings, Charges charges) {

    /**
     * The paid trips the tourist will take ({@code active}: CONFIRMED, soonest first) and took ({@code past}:
     * COMPLETED, most recent first). Unpaid, expired and cancelled bookings are not listed.
     *
     * @param itineraries the itineraries of the listed bookings, and whether the whole itinerary can be cancelled
     */
    public record Bookings(List<DashboardBooking> active, List<DashboardBooking> past,
            List<DashboardItinerary> itineraries) {
    }

    /**
     * A paid booking.
     *
     * @param itineraryId      the itinerary it was booked with; null for a single trip
     * @param payment          the payment that paid it
     * @param cancellable      whether the tourist can cancel it now (paid, and its trip has not started)
     * @param refundPercentNow what cancelling it now gives back (BR16: 100, 50 or 0); null when it cannot be cancelled
     * @param progress         how its trip is really going: started, ended, and where its vehicle is
     */
    public record DashboardBooking(UUID id, int seats, BigDecimal price, BookingState status, String code,
            UUID itineraryId, BookingDetailsResponse.Trip trip, BookingPayment payment, boolean cancellable,
            Integer refundPercentNow, TripProgress progress) {
    }

    /**
     * How a booked trip is really going: the operator starts and ends it, maybe late, so the scheduled times are not
     * enough.
     *
     * @param state       SCHEDULED until the operator starts it, IN_PROGRESS, then COMPLETED; or CANCELLED
     * @param actualStart when it really started; null until it starts
     * @param actualEnd   when it really ended; null until it ends
     * @param vehicle     where its vehicle is, from the fleet telemetry (SCRUM-429); only while the trip is in
     *                    progress and the booking is paid, and null until the vehicle reports a position
     */
    public record TripProgress(TripState state, Instant actualStart, Instant actualEnd, VehiclePosition vehicle) {
    }

    /**
     * Where a trip's vehicle is, from its last telemetry reading.
     *
     * @param updatedAt when the vehicle sent that reading
     */
    public record VehiclePosition(BigDecimal latitude, BigDecimal longitude, Instant updatedAt) {
    }

    /**
     * The payment that paid a booking.
     *
     * @param amount this booking's share of the payment (an itinerary or a cart is paid in one payment, BR25)
     */
    public record BookingPayment(UUID id, BigDecimal amount, PaymentMethodType method, PaymentStatus status) {
    }

    /**
     * @param cancellable whether the whole itinerary can be cancelled now (booked, and none of its trips started)
     */
    public record DashboardItinerary(UUID id, ItineraryState status, boolean cancellable) {
    }

    /**
     * The tourist's payments and refunds, newest first, and what they add up to.
     *
     * @param totalSpent {@code totalPaid} minus {@code totalRefunded}
     */
    public record Charges(List<ChargeEntry> entries, BigDecimal totalPaid, BigDecimal totalRefunded,
            BigDecimal totalSpent) {
    }

    /**
     * A payment that went through, or a refund of a cancelled booking.
     *
     * @param id            the payment's or the refund's id
     * @param at            when the payment was made or the refund recorded
     * @param method        how it was paid (for a refund: how the payment it goes back to was made)
     * @param paymentStatus the payment's status; null for a refund
     * @param percent       the share of the booking's price given back (BR16); null for a payment
     * @param refundStatus  PENDING until the payment provider takes it, then SUCCEEDED; null for a payment
     * @param itineraryId   the itinerary paid, or the itinerary of the refunded booking; null otherwise
     * @param tripTitles    the trips paid (by start), or the trip of the refunded booking
     */
    public record ChargeEntry(ChargeType type, UUID id, Instant at, BigDecimal amount, PaymentMethodType method,
            PaymentStatus paymentStatus, Integer percent, RefundStatus refundStatus, UUID itineraryId,
            List<String> tripTitles) {
    }

    public enum ChargeType {
        PAYMENT,
        REFUND
    }
}
