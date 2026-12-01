package ua.tqs.joyride.unit.tourist;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.ChargeEntry;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.ChargeType;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.Charges;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentMethod;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.payment.Refund;
import ua.tqs.joyride.entity.payment.RefundStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.service.tourist.ChargeHistory;

/**
 * The payments and charges part of the tourist dashboard (SCRUM-68): the payments that went through and every
 * recorded refund (pending or taken), newest first, and the total spent: paid minus refunded, to the cent. A payment
 * counts once, however many bookings it paid (an itinerary or a cart, BR25), and still counts after its bookings were
 * cancelled (what was not given back was spent).
 */
class ChargeHistoryTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    @Nested
    class Totals {

        /** AC3: an empty state, never null. */
        @Test
        void areZeroWithNothing() {
            Charges charges = ChargeHistory.of(List.of(), List.of());

            assertThat(charges.entries()).isEmpty();
            assertThat(charges.totalPaid()).isEqualTo(ZERO);
            assertThat(charges.totalRefunded()).isEqualTo(ZERO);
            assertThat(charges.totalSpent()).isEqualTo(ZERO);
        }

        /** AC2: 20.00 + 30.00 paid, 50% of the 30.00 given back (BR16). */
        @Test
        void totalSpentIsPaidMinusRefunded() {
            Booking first = booking("Ria at dawn", "20.00", null);
            Booking second = booking("Old town by tuk-tuk", "30.00", null);
            Payment paidFirst = payment(PaymentStatus.SUCCEEDED, days(-3), first);
            Payment paidSecond = payment(PaymentStatus.SUCCEEDED, days(-2), second);

            Charges charges = ChargeHistory.of(List.of(paidFirst, paidSecond),
                    List.of(refund(paidSecond, second, "15.00", 50, RefundStatus.SUCCEEDED, days(-1))));

            assertThat(charges.totalPaid()).isEqualByComparingTo("50.00");
            assertThat(charges.totalRefunded()).isEqualByComparingTo("15.00");
            assertThat(charges.totalSpent()).isEqualTo(new BigDecimal("35.00"));
        }

        /** To the cent: 50% of 3.33 is 1.66 (rounded down by the cancellation, BR16), so 1.67 was spent. */
        @Test
        void areExactToTheCent() {
            Booking booking = booking("Ria at dawn", "3.33", null);
            Payment payment = payment(PaymentStatus.SUCCEEDED, days(-2), booking);

            Charges charges = ChargeHistory.of(List.of(payment),
                    List.of(refund(payment, booking, "1.66", 50, RefundStatus.SUCCEEDED, days(-1))));

            assertThat(charges.totalSpent()).isEqualTo(new BigDecimal("1.67"));
        }

        /** Every recorded refund counts, also one the payment provider has not taken yet. */
        @Test
        void subtractPendingRefundsToo() {
            Booking booking = booking("Ria at dawn", "20.00", null);
            Payment payment = payment(PaymentStatus.SUCCEEDED, days(-2), booking);

            Charges charges = ChargeHistory.of(List.of(payment),
                    List.of(refund(payment, booking, "10.00", 50, RefundStatus.PENDING, days(-1))));

            assertThat(charges.totalSpent()).isEqualByComparingTo("10.00");
        }

        /** Cancelled 24h or more before the trip: all of it back, nothing spent; the payment is then REFUNDED. */
        @Test
        void areZeroForAPaymentGivenBackWhole() {
            Booking booking = booking("Ria at dawn", "20.00", null);
            Payment payment = payment(PaymentStatus.REFUNDED, days(-2), booking);

            Charges charges = ChargeHistory.of(List.of(payment),
                    List.of(refund(payment, booking, "20.00", 100, RefundStatus.SUCCEEDED, days(-1))));

            assertThat(charges.entries()).extracting(ChargeEntry::type)
                    .containsExactly(ChargeType.REFUND, ChargeType.PAYMENT);
            assertThat(charges.totalPaid()).isEqualByComparingTo("20.00");
            assertThat(charges.totalSpent()).isEqualTo(ZERO);
        }

        /** BR25: one payment of 45.00 for three trips is one charge, not three. */
        @Test
        void countAPaymentOfSeveralBookingsOnce() {
            Itinerary itinerary = itinerary();
            Payment payment = payment(PaymentStatus.SUCCEEDED, days(-1),
                    booking("Ria at dawn", "15.00", itinerary),
                    booking("Old town by tuk-tuk", "15.00", itinerary),
                    booking("Costa Nova beaches", "15.00", itinerary));

            Charges charges = ChargeHistory.of(List.of(payment, payment), List.of());

            assertThat(charges.entries()).hasSize(1);
            assertThat(charges.totalSpent()).isEqualByComparingTo("45.00");
        }
    }

    @Nested
    class Entries {

        @Test
        void aPaymentShowsWhatItPaidAndHow() {
            Booking booking = booking("Ria at dawn", "20.00", null);
            Payment payment = payment(PaymentStatus.SUCCEEDED, days(-1), booking);

            ChargeEntry entry = ChargeHistory.of(List.of(payment), List.of()).entries().getFirst();

            assertThat(entry.type()).isEqualTo(ChargeType.PAYMENT);
            assertThat(entry.id()).isEqualTo(payment.getId());
            assertThat(entry.at()).isEqualTo(payment.getCreatedAt());
            assertThat(entry.amount()).isEqualByComparingTo("20.00");
            assertThat(entry.method()).isEqualTo(PaymentMethodType.CARD);
            assertThat(entry.paymentStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
            assertThat(entry.percent()).isNull();
            assertThat(entry.refundStatus()).isNull();
            assertThat(entry.itineraryId()).isNull();
            assertThat(entry.tripTitles()).containsExactly("Ria at dawn");
        }

        /** The trips of an itinerary paid in one step, in the order they leave. */
        @Test
        void aPaymentOfAnItineraryNamesItAndItsTrips() {
            Itinerary itinerary = itinerary();
            Booking later = booking("Costa Nova beaches", "15.00", itinerary);
            later.getTrip().setScheduledStart(NOW.plus(Duration.ofDays(3)));
            Booking sooner = booking("Ria at dawn", "15.00", itinerary);
            sooner.getTrip().setScheduledStart(NOW.plus(Duration.ofDays(2)));
            Payment payment = payment(PaymentStatus.SUCCEEDED, days(-1), later, sooner);

            ChargeEntry entry = ChargeHistory.of(List.of(payment), List.of()).entries().getFirst();

            assertThat(entry.itineraryId()).isEqualTo(itinerary.getId());
            assertThat(entry.tripTitles()).containsExactly("Ria at dawn", "Costa Nova beaches");
        }

        /** A cart may pay single trips and an itinerary together: it is not the payment of one itinerary. */
        @Test
        void aPaymentOfACartNamesNoItinerary() {
            Payment payment = payment(PaymentStatus.SUCCEEDED, days(-1),
                    booking("Ria at dawn", "15.00", itinerary()),
                    booking("Old town by tuk-tuk", "20.00", null));

            ChargeEntry entry = ChargeHistory.of(List.of(payment), List.of()).entries().getFirst();

            assertThat(entry.itineraryId()).isNull();
            assertThat(entry.tripTitles()).hasSize(2);
        }

        @Test
        void aRefundShowsItsTripPercentAndStatus() {
            Itinerary itinerary = itinerary();
            Booking booking = booking("Ria at dawn", "30.00", itinerary);
            Payment payment = payment(PaymentStatus.SUCCEEDED, days(-2), booking);
            Refund refund = refund(payment, booking, "15.00", 50, RefundStatus.PENDING, days(-1));

            ChargeEntry entry = ChargeHistory.of(List.of(payment), List.of(refund)).entries().getFirst();

            assertThat(entry.type()).isEqualTo(ChargeType.REFUND);
            assertThat(entry.id()).isEqualTo(refund.getId());
            assertThat(entry.at()).isEqualTo(refund.getCreatedAt());
            assertThat(entry.amount()).isEqualByComparingTo("15.00");
            assertThat(entry.method()).as("back to the card it was paid with").isEqualTo(PaymentMethodType.CARD);
            assertThat(entry.paymentStatus()).isNull();
            assertThat(entry.percent()).isEqualTo(50);
            assertThat(entry.refundStatus()).isEqualTo(RefundStatus.PENDING);
            assertThat(entry.itineraryId()).isEqualTo(itinerary.getId());
            assertThat(entry.tripTitles()).containsExactly("Ria at dawn");
        }

        /** Newest first, payments and refunds together. */
        @Test
        void areNewestFirst() {
            Booking first = booking("Ria at dawn", "20.00", null);
            Booking second = booking("Old town by tuk-tuk", "30.00", null);
            Payment paidFirst = payment(PaymentStatus.SUCCEEDED, days(-3), first);
            Payment paidSecond = payment(PaymentStatus.SUCCEEDED, days(-1), second);
            Refund refund = refund(paidFirst, first, "10.00", 50, RefundStatus.SUCCEEDED, days(-2));

            List<ChargeEntry> entries = ChargeHistory.of(List.of(paidFirst, paidSecond), List.of(refund)).entries();

            assertThat(entries).extracting(ChargeEntry::id)
                    .containsExactly(paidSecond.getId(), refund.getId(), paidFirst.getId());
        }

        /** A refund always comes after its payment, so at the same instant it is listed first. */
        @Test
        void aRefundAtTheSameInstantAsAPaymentComesFirst() {
            Booking booking = booking("Ria at dawn", "20.00", null);
            Payment payment = payment(PaymentStatus.SUCCEEDED, days(-1), booking);
            Refund refund = refund(payment, booking, "20.00", 100, RefundStatus.SUCCEEDED, days(-1));

            List<ChargeEntry> entries = ChargeHistory.of(List.of(payment), List.of(refund)).entries();

            assertThat(entries).extracting(ChargeEntry::type).containsExactly(ChargeType.REFUND, ChargeType.PAYMENT);
        }
    }

    @Nested
    class LeftOut {

        /** Not charges: still waiting for Stripe, or declined. */
        @ParameterizedTest
        @EnumSource(value = PaymentStatus.class, names = {"PENDING", "FAILED"})
        void aPaymentThatDidNotGoThrough(PaymentStatus status) {
            Payment payment = payment(status, days(-1), booking("Ria at dawn", "20.00", null));

            Charges charges = ChargeHistory.of(List.of(payment), List.of());

            assertThat(charges.entries()).isEmpty();
            assertThat(charges.totalSpent()).isEqualTo(ZERO);
        }

        /**
         * A payment Stripe confirmed after the booking's 15 minutes to pay (BR15) is given back whole at once, with no
         * refund recorded (SCRUM-62): it bought nothing, so it is neither listed nor spent.
         */
        @Test
        void aPaymentGivenBackWholeWhenItArrivedTooLate() {
            Payment payment = payment(PaymentStatus.REFUNDED, days(-1), booking("Ria at dawn", "20.00", null));

            Charges charges = ChargeHistory.of(List.of(payment), List.of());

            assertThat(charges.entries()).isEmpty();
            assertThat(charges.totalPaid()).isEqualTo(ZERO);
            assertThat(charges.totalSpent()).isEqualTo(ZERO);
        }
    }

    // ----- Helpers -----

    private static Instant days(int days) {
        return NOW.plus(Duration.ofDays(days));
    }

    /** One seat on a trip with this title and price, leaving in two days. */
    private static Booking booking(String title, String price, Itinerary itinerary) {
        Trip trip = new Trip();
        trip.setTitle(title);
        trip.setPrice(new BigDecimal(price));
        trip.setScheduledStart(NOW.plus(Duration.ofDays(2)));
        Booking booking = new Booking();
        ReflectionTestUtils.setField(booking, "id", UUID.randomUUID());
        booking.setTrip(trip);
        booking.setSeats(1);
        booking.setPrice(trip.getPrice());
        booking.setItinerary(itinerary);
        return booking;
    }

    private static Itinerary itinerary() {
        Itinerary itinerary = new Itinerary();
        ReflectionTestUtils.setField(itinerary, "id", UUID.randomUUID());
        itinerary.setStatus(ItineraryState.BOOKED);
        return itinerary;
    }

    /** A payment by card of these bookings, for their total, made {@code at}. */
    private static Payment payment(PaymentStatus status, Instant at, Booking... bookings) {
        PaymentMethod card = new PaymentMethod();
        card.setMethod(PaymentMethodType.CARD);
        Payment payment = new Payment();
        ReflectionTestUtils.setField(payment, "id", UUID.randomUUID());
        payment.setMethod(card);
        payment.setStatus(status);
        payment.setCreatedAt(at);
        payment.getBookings().addAll(List.of(bookings));
        payment.setAmount(List.of(bookings).stream().map(Booking::getPrice).reduce(BigDecimal.ZERO, BigDecimal::add));
        return payment;
    }

    private static Refund refund(Payment payment, Booking booking, String amount, int percent, RefundStatus status,
            Instant at) {
        Refund refund = new Refund();
        ReflectionTestUtils.setField(refund, "id", UUID.randomUUID());
        refund.setPayment(payment);
        refund.setBooking(booking);
        refund.setAmount(new BigDecimal(amount));
        refund.setPercent(percent);
        refund.setStatus(status);
        refund.setCreatedAt(at);
        return refund;
    }
}
