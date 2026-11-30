package ua.tqs.joyride.service.tourist;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.ChargeEntry;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.ChargeType;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.Charges;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentMethod;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.payment.Refund;
import ua.tqs.joyride.entity.tourist.Booking;

/**
 * The payments and charges part of the tourist dashboard (SCRUM-68), with no state: the payments that went through
 * and every recorded refund, newest first, and the total spent (paid minus refunded).
 */
public final class ChargeHistory {

    /**
     * Newest first; at the same instant a refund before a payment, as a refund always comes after the payment it
     * gives back.
     */
    private static final Comparator<ChargeEntry> NEWEST_FIRST = Comparator.comparing(ChargeEntry::at).reversed()
            .thenComparing(ChargeEntry::type, Comparator.reverseOrder());

    private ChargeHistory() {
    }

    /**
     * The history of these payments and refunds. A payment counts once, whatever number of bookings it paid; a
     * payment that did not go through (PENDING, FAILED) is not a charge; a payment given back whole when it arrived
     * too late (REFUNDED, with no recorded refund) bought nothing and is left out.
     */
    public static Charges of(Collection<Payment> payments, Collection<Refund> refunds) {
        Set<UUID> refundedPayments = refunds.stream().map(refund -> refund.getPayment().getId())
                .collect(Collectors.toSet());
        List<Payment> charged = payments.stream()
                .filter(payment -> isCharge(payment, refundedPayments))
                .collect(Collectors.toMap(Payment::getId, Function.identity(), (same, again) -> same,
                        LinkedHashMap::new))
                .values().stream().toList();

        BigDecimal paid = sum(charged.stream().map(Payment::getAmount));
        BigDecimal refunded = sum(refunds.stream().map(Refund::getAmount));
        List<ChargeEntry> entries = Stream.concat(charged.stream().map(ChargeHistory::entryOf),
                        refunds.stream().map(ChargeHistory::entryOf))
                .sorted(NEWEST_FIRST)
                .toList();
        return new Charges(entries, paid, refunded, paid.subtract(refunded));
    }

    private static boolean isCharge(Payment payment, Set<UUID> refundedPayments) {
        return payment.getStatus() == PaymentStatus.SUCCEEDED
                || (payment.getStatus() == PaymentStatus.REFUNDED && refundedPayments.contains(payment.getId()));
    }

    private static ChargeEntry entryOf(Payment payment) {
        List<Booking> paid = payment.getBookings().stream()
                .sorted(Comparator.comparing(booking -> booking.getTrip().getScheduledStart()))
                .toList();
        return new ChargeEntry(ChargeType.PAYMENT, payment.getId(), payment.getCreatedAt(), payment.getAmount(),
                methodOf(payment), payment.getStatus(), null, null, itineraryPaid(paid), titlesOf(paid));
    }

    private static ChargeEntry entryOf(Refund refund) {
        Booking booking = refund.getBooking();
        return new ChargeEntry(ChargeType.REFUND, refund.getId(), refund.getCreatedAt(), refund.getAmount(),
                methodOf(refund.getPayment()), null, refund.getPercent(), refund.getStatus(),
                itineraryIdOf(booking), titlesOf(List.of(booking)));
    }

    /** The itinerary the payment paid, when all its bookings are of one itinerary; null for a single trip or a cart. */
    private static UUID itineraryPaid(List<Booking> paid) {
        Set<UUID> itineraries = paid.stream().map(ChargeHistory::itineraryIdOf).collect(Collectors.toSet());
        return itineraries.size() == 1 ? itineraries.iterator().next() : null;
    }

    /** The booking's itinerary; null for a single trip. Shared with {@link DashboardService}. */
    static UUID itineraryIdOf(Booking booking) {
        Itinerary itinerary = booking.getItinerary();
        return itinerary == null ? null : itinerary.getId();
    }

    private static List<String> titlesOf(List<Booking> bookings) {
        return bookings.stream().map(booking -> booking.getTrip().getTitle()).toList();
    }

    /** How the payment was made; null when it has no method. Shared with {@link DashboardService}. */
    static PaymentMethodType methodOf(Payment payment) {
        PaymentMethod method = payment.getMethod();
        return method == null ? null : method.getMethod();
    }

    private static BigDecimal sum(Stream<BigDecimal> amounts) {
        return amounts.filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.UNNECESSARY);
    }
}
