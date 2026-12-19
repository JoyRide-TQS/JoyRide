package ua.tqs.joyride.unit.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static ua.tqs.joyride.unit.support.TestEntities.bookingStatus;
import static ua.tqs.joyride.unit.support.TestEntities.withId;
import static ua.tqs.joyride.unit.support.TestUsers.tourist;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.tourist.CancellationResponse;
import ua.tqs.joyride.dto.tourist.CancellationResponse.CancelledBooking;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.payment.Refund;
import ua.tqs.joyride.entity.payment.RefundStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.tourist.ItineraryRepository;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.payment.RefundRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.payment.BookingRefunds;
import ua.tqs.joyride.service.payment.RefundSender;
import ua.tqs.joyride.service.tourist.CancellationService;

/**
 * Cancelling bookings (SCRUM-61), with the repositories and the refund sender mocked: a booking of a single trip, one
 * trip of an itinerary or a whole itinerary. An unpaid booking is cancelled with no refund; a paid one is refunded by
 * BR16 (100% from 24h before the trip, 50% from 2h, nothing after; in full when the operator rescheduled the trip),
 * rounded down to the cent, never more than its payment (BR27). A booking already cancelled, completed or expired, or
 * whose trip already started, cannot be cancelled (AC6).
 */
@ExtendWith(MockitoExtension.class)
class CancellationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final Duration TIME_TO_PAY = Duration.ofMinutes(15);
    private static final Duration IN_THREE_DAYS = Duration.ofDays(3);
    private static final UUID TOURIST_ID = UUID.randomUUID();
    private static final String INTENT_ID = "pi_test_1";

    @Mock
    private BookingRepository bookings;

    @Mock
    private BookingStatusRepository statuses;

    @Mock
    private ItineraryRepository itineraries;

    @Mock
    private PaymentRepository payments;

    @Mock
    private RefundRepository refunds;

    /** Sends the recorded refunds to the payment provider once the cancellation is committed (RefundSenderTest). */
    @Mock
    private RefundSender sender;

    @Mock
    private CurrentUserProvider currentUser;

    private CancellationService service;

    @BeforeEach
    void setUp() {
        when(currentUser.currentUser()).thenReturn(tourist(TOURIST_ID));
        lenient().when(statuses.findByStatus(any()))
                .thenAnswer(call -> Optional.of(bookingStatus(call.getArgument(0))));
        lenient().when(refunds.refundedOfPayment(any())).thenReturn(BigDecimal.ZERO);
        lenient().when(refunds.save(any(Refund.class))).thenAnswer(call -> call.getArgument(0));
        Clock clock = Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE);
        service = new CancellationService(bookings, statuses, itineraries,
                new BookingRefunds(payments, refunds, sender, clock), currentUser, clock);
    }

    @Nested
    class CancelAnUnpaidBooking {

        /** AC5: no refund; its seats are free again, as a CANCELLED booking holds none. */
        @Test
        void isCancelledWithNoRefund() {
            Booking booking = mine(unpaid("20.00", IN_THREE_DAYS));

            CancellationResponse response = service.cancelBooking(booking.getId());

            assertThat(response.bookings()).containsExactly(
                    new CancelledBooking(booking.getId(), BookingState.CANCELLED, 0, BigDecimal.ZERO.setScale(2)));
            assertThat(response.totalRefund()).isEqualByComparingTo("0");
            assertThat(stateOf(booking)).isEqualTo(BookingState.CANCELLED);
            verifyNoInteractions(sender);
            verify(refunds, never()).save(any());
        }

        /** Its 15 minutes to pay are over (BR15): it is EXPIRED, even before the expiry job marks it. */
        @Test
        void oneWhoseTimeToPayIsOverIsRefused() {
            Booking booking = mine(unpaid("20.00", IN_THREE_DAYS));
            booking.setCreatedAt(NOW.minus(TIME_TO_PAY).minusSeconds(1));

            assertRefused(() -> service.cancelBooking(booking.getId()));
            assertThat(stateOf(booking)).isNotEqualTo(BookingState.CANCELLED);
        }
    }

    @Nested
    class CancelAPaidBooking {

        /** AC1 (BR16), for a booking of 20.00. */
        @ParameterizedTest(name = "{0} before the trip: {1}% ({2})")
        @CsvSource({
            "PT24H,      100, 20.00",
            "PT23H59M,    50, 10.00",
            "PT2H,        50, 10.00",
            "PT1H59M,      0,  0.00"
        })
        void isRefundedByTheTimeBeforeTheTrip(Duration beforeTheTrip, int percent, String refund) {
            Booking booking = mine(paid("20.00", beforeTheTrip));
            Payment payment = paidWith(booking);

            CancellationResponse response = service.cancelBooking(booking.getId());

            assertThat(response.bookings()).singleElement().satisfies(cancelled -> {
                assertThat(cancelled.id()).isEqualTo(booking.getId());
                assertThat(cancelled.status()).isEqualTo(BookingState.CANCELLED);
                assertThat(cancelled.refundPercent()).isEqualTo(percent);
                assertThat(cancelled.refundAmount()).isEqualByComparingTo(refund);
            });
            assertThat(response.totalRefund()).isEqualByComparingTo(refund);
            assertThat(stateOf(booking)).isEqualTo(BookingState.CANCELLED);
            if (percent > 0) {
                verifyRefunded(booking, refund);
                assertThat(savedRefund()).satisfies(saved -> {
                    assertThat(saved.getPayment()).isEqualTo(payment);
                    assertThat(saved.getBooking()).isEqualTo(booking);
                    assertThat(saved.getAmount()).isEqualByComparingTo(refund);
                    assertThat(saved.getPercent()).isEqualTo(percent);
                    assertThat(saved.getCreatedAt()).isEqualTo(NOW);
                });
            } else {
                verifyNoInteractions(sender);
                verify(refunds, never()).save(any());
            }
        }

        /** Never half a cent more: 50% of 3.33 is 1.66. */
        @Test
        void isRoundedDownToTheCent() {
            Booking booking = mine(paid("3.33", Duration.ofHours(10)));
            paidWith(booking);

            CancellationResponse response = service.cancelBooking(booking.getId());

            assertThat(response.totalRefund()).isEqualByComparingTo("1.66");
            verifyRefunded(booking, "1.66");
        }

        /**
         * The refund is recorded PENDING with the cancellation and only sent to the payment provider once that is
         * committed, with the amount recorded (how it is sent: RefundSenderTest).
         */
        @Test
        void theRefundIsRecordedAndSentOnlyOnceTheCancellationIsCommitted() {
            Booking booking = mine(paid("20.00", IN_THREE_DAYS));
            paidWith(booking);

            service.cancelBooking(booking.getId());

            Refund refund = savedRefund();
            assertThat(refund.getStatus()).isEqualTo(RefundStatus.PENDING);
            verify(sender).sendAfterCommit(refund);
        }

        /**
         * SCRUM-55 AC4: the operator rescheduled the trip, so the tourist gets everything back, even an hour before
         * (BR16 alone would give nothing).
         */
        @Test
        void aRescheduledTripIsRefundedInFullWhateverTheTimeLeft() {
            Booking booking = mine(paid("20.00", Duration.ofHours(1)));
            booking.setRescheduledAt(NOW.minus(Duration.ofDays(1)));
            paidWith(booking);

            CancellationResponse response = service.cancelBooking(booking.getId());

            assertThat(response.bookings()).containsExactly(
                    new CancelledBooking(booking.getId(), BookingState.CANCELLED, 100, new BigDecimal("20.00")));
            verifyRefunded(booking, "20.00");
        }

        /** A rescheduled trip that already started can no longer be cancelled either. */
        @Test
        void aRescheduledTripThatAlreadyStartedIsRefused() {
            Booking booking = mine(paid("20.00", Duration.ofMinutes(-5)));
            booking.setRescheduledAt(NOW.minus(Duration.ofDays(1)));
            paidWith(booking);

            assertRefused(() -> service.cancelBooking(booking.getId()));
            assertThat(stateOf(booking)).isEqualTo(BookingState.CONFIRMED);
        }

        @Test
        void aPaymentRefundedInFullIsREFUNDED() {
            Booking booking = mine(paid("20.00", IN_THREE_DAYS));
            Payment payment = paidWith(booking);

            service.cancelBooking(booking.getId());

            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        }

        @Test
        void aPaymentRefundedInPartStaysSUCCEEDED() {
            Booking booking = mine(paid("20.00", Duration.ofHours(10)));
            Payment payment = paidWith(booking);

            service.cancelBooking(booking.getId());

            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        }

        /** The cart paid several bookings in one payment: only the cancelled one's part goes back. */
        @Test
        void onlyItsPartOfAPaymentOfSeveralBookingsIsRefunded() {
            Booking cancelled = mine(paid("10.00", IN_THREE_DAYS));
            Booking kept = paid("20.00", IN_THREE_DAYS);
            Payment payment = paidWith(cancelled, kept);

            service.cancelBooking(cancelled.getId());

            verifyRefunded(cancelled, "10.00");
            assertThat(stateOf(kept)).isEqualTo(BookingState.CONFIRMED);
            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        }

        /** What other bookings of the payment already got back counts: together, the whole payment. */
        @Test
        void theLastPartOfAPaymentCompletesItsRefund() {
            Booking first = paid("10.00", IN_THREE_DAYS);
            first.setStatus(bookingStatus(BookingState.CANCELLED));
            Booking last = mine(paid("20.00", IN_THREE_DAYS));
            Payment payment = paidWith(first, last);
            when(refunds.refundedOfPayment(payment.getId())).thenReturn(new BigDecimal("10.00"));

            service.cancelBooking(last.getId());

            verifyRefunded(last, "20.00");
            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        }

        /** BR27: refunding the booking would give back more than the payment; nothing is refunded or changed. */
        @Test
        void neverRefundsMoreThanWasPaid() {
            Booking booking = mine(paid("20.00", IN_THREE_DAYS));
            Payment payment = paidWith(booking, paid("10.00", IN_THREE_DAYS));
            when(refunds.refundedOfPayment(payment.getId())).thenReturn(new BigDecimal("10.01"));

            assertRefused(() -> service.cancelBooking(booking.getId()));
            assertThat(stateOf(booking)).isEqualTo(BookingState.CONFIRMED);
        }

        /**
         * CONFIRMED with no online payment behind it (e.g. development data; paying in person is another story,
         * US17): there is no card to give the money back to, so it is cancelled with no refund.
         */
        @Test
        void aBookingNotPaidOnlineIsCancelledWithNoRefund() {
            Booking booking = mine(paid("20.00", IN_THREE_DAYS));
            when(payments.lockPaymentOfBooking(eq(booking.getId()), any())).thenReturn(Optional.empty());

            CancellationResponse response = service.cancelBooking(booking.getId());

            assertThat(response.bookings()).containsExactly(
                    new CancelledBooking(booking.getId(), BookingState.CANCELLED, 0, BigDecimal.ZERO.setScale(2)));
            assertThat(stateOf(booking)).isEqualTo(BookingState.CANCELLED);
            verifyNoInteractions(sender);
            verify(refunds, never()).save(any());
        }
    }

    @Nested
    class CancellationNotAllowed {

        /** AC6: already cancelled or completed; or expired, as it holds no seats and was never paid. */
        @ParameterizedTest
        @EnumSource(value = BookingState.class, names = {"CANCELLED", "COMPLETED", "EXPIRED"})
        void aBookingThatIsNoLongerActiveIsRefused(BookingState state) {
            Booking booking = mine(paid("20.00", IN_THREE_DAYS));
            booking.setStatus(bookingStatus(state));

            assertRefused(() -> service.cancelBooking(booking.getId()));
            assertThat(stateOf(booking)).isEqualTo(state);
        }

        /** AC6: from its start time on, paid or not (an unpaid one still within its 15 minutes to pay). */
        @ParameterizedTest(name = "{0}, {1} after the start")
        @CsvSource({"CONFIRMED, PT0S", "CONFIRMED, PT30M", "PENDING_PAYMENT, PT0S"})
        void aTripThatAlreadyStartedIsRefused(BookingState state, Duration afterTheStart) {
            Booking booking = mine(state == BookingState.CONFIRMED ? paid("20.00", afterTheStart.negated())
                    : unpaid("20.00", afterTheStart.negated()));

            assertRefused(() -> service.cancelBooking(booking.getId()));
            assertThat(stateOf(booking)).isEqualTo(state);
        }

        @Test
        void anotherTouristsOrUnknownBookingIsNotFound() {
            UUID unknown = UUID.randomUUID();
            when(bookings.lockByIdAndTourist(unknown, TOURIST_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.cancelBooking(unknown)).isInstanceOf(ResourceNotFoundException.class);
            verifyNoInteractions(sender);
        }
    }

    @Nested
    class CancelOneTripOfAnItinerary {

        /** AC3: only that trip is cancelled and refunded; the others stay CONFIRMED and the itinerary BOOKED. */
        @Test
        void onlyThatTripIsCancelledAndRefunded() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);
            List<Booking> trips = itsBookings(itinerary, paid("10.00", IN_THREE_DAYS), paid("20.00", IN_THREE_DAYS));
            paidWith(trips.get(0), trips.get(1));
            mine(trips.get(0));

            CancellationResponse response = service.cancelBooking(trips.get(0).getId());

            assertThat(response.bookings()).extracting(CancelledBooking::id).containsExactly(trips.get(0).getId());
            verifyRefunded(trips.get(0), "10.00");
            assertThat(stateOf(trips.get(1))).isEqualTo(BookingState.CONFIRMED);
            assertThat(itinerary.getStatus()).isEqualTo(ItineraryState.BOOKED);
        }

        /** In the cart (not paid yet): no refund, and the other trips can still be paid. */
        @Test
        void anUnpaidTripIsCancelledWithNoRefund() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);
            List<Booking> trips = itsBookings(itinerary, unpaid("10.00", IN_THREE_DAYS),
                    unpaid("20.00", IN_THREE_DAYS));
            mine(trips.get(0));

            service.cancelBooking(trips.get(0).getId());

            assertThat(stateOf(trips.get(0))).isEqualTo(BookingState.CANCELLED);
            assertThat(stateOf(trips.get(1))).isEqualTo(BookingState.PENDING_PAYMENT);
            assertThat(itinerary.getStatus()).isEqualTo(ItineraryState.BOOKED);
            verifyNoInteractions(sender);
        }

        /** Its last trip still active is cancelled: the itinerary is CANCELLED too. */
        @Test
        void cancellingItsLastActiveTripCancelsTheItinerary() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);
            Booking alreadyCancelled = paid("10.00", IN_THREE_DAYS);
            alreadyCancelled.setStatus(bookingStatus(BookingState.CANCELLED));
            List<Booking> trips = itsBookings(itinerary, alreadyCancelled, paid("20.00", IN_THREE_DAYS));
            paidWith(trips.get(0), trips.get(1));
            mine(trips.get(1));

            service.cancelBooking(trips.get(1).getId());

            assertThat(itinerary.getStatus()).isEqualTo(ItineraryState.CANCELLED);
        }

        /** A trip left unpaid past its 15 minutes counts as gone too: nothing is left of the itinerary. */
        @Test
        void cancellingItsLastTripBesideAnExpiredOneCancelsTheItinerary() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);
            Booking expired = unpaid("10.00", IN_THREE_DAYS);
            expired.setStatus(bookingStatus(BookingState.EXPIRED));
            List<Booking> trips = itsBookings(itinerary, expired, unpaid("20.00", IN_THREE_DAYS));
            mine(trips.get(1));

            service.cancelBooking(trips.get(1).getId());

            assertThat(itinerary.getStatus()).isEqualTo(ItineraryState.CANCELLED);
        }

        /**
         * A trip of the itinerary already happened (COMPLETED): cancelling the one left does not make the whole
         * itinerary CANCELLED, as part of it was done.
         */
        @Test
        void anItineraryWithACompletedTripStaysBooked() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);
            Booking done = paid("10.00", Duration.ofHours(-5));
            done.setStatus(bookingStatus(BookingState.COMPLETED));
            List<Booking> trips = itsBookings(itinerary, done, paid("20.00", IN_THREE_DAYS));
            paidWith(trips.get(0), trips.get(1));
            mine(trips.get(1));

            service.cancelBooking(trips.get(1).getId());

            assertThat(stateOf(trips.get(1))).isEqualTo(BookingState.CANCELLED);
            assertThat(itinerary.getStatus()).isEqualTo(ItineraryState.BOOKED);
        }

        /**
         * All the itinerary's bookings are locked, not only the one cancelled, so two of its trips cancelled at the
         * same time are handled one after the other and the second sees the first CANCELLED.
         */
        @Test
        void lockingOneTripLocksTheWholeItinerary() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);
            List<Booking> trips = itsBookings(itinerary, unpaid("10.00", IN_THREE_DAYS),
                    unpaid("20.00", IN_THREE_DAYS));
            mine(trips.get(0));

            service.cancelBooking(trips.get(0).getId());

            verify(bookings).lockAllOfItinerary(itinerary.getId(), TOURIST_ID);
            verify(bookings, never()).lockByIdAndTourist(any(), any());
        }
    }

    @Nested
    class CancelAWholeItinerary {

        /** AC4: trips leaving in 1h30, 23h and 31h, paid together: 0%, 50% (of 3.33: 1.66) and 100%. */
        @Test
        void eachBookingIsRefundedByItsOwnTimeRule() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);
            List<Booking> trips = itsBookings(itinerary, paid("5.00", Duration.ofMinutes(90)),
                    paid("3.33", Duration.ofHours(23)), paid("20.00", Duration.ofHours(31)));
            paidWith(trips.toArray(Booking[]::new));

            CancellationResponse response = service.cancelItinerary(itinerary.getId());

            assertThat(response.bookings()).containsExactlyInAnyOrder(
                    new CancelledBooking(trips.get(0).getId(), BookingState.CANCELLED, 0, new BigDecimal("0.00")),
                    new CancelledBooking(trips.get(1).getId(), BookingState.CANCELLED, 50, new BigDecimal("1.66")),
                    new CancelledBooking(trips.get(2).getId(), BookingState.CANCELLED, 100, new BigDecimal("20.00")));
            assertThat(response.totalRefund()).isEqualByComparingTo("21.66");
            verifyRefunded(trips.get(1), "1.66");
            verifyRefunded(trips.get(2), "20.00");
            verify(sender, times(2)).sendAfterCommit(any());
            verify(refunds, times(2)).save(any());
            assertThat(trips).allSatisfy(booking -> assertThat(stateOf(booking)).isEqualTo(BookingState.CANCELLED));
            assertThat(itinerary.getStatus()).isEqualTo(ItineraryState.CANCELLED);
        }

        @Test
        void anUnpaidItineraryIsCancelledWithNoRefund() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);
            List<Booking> trips = itsBookings(itinerary, unpaid("10.00", IN_THREE_DAYS),
                    unpaid("20.00", IN_THREE_DAYS));

            CancellationResponse response = service.cancelItinerary(itinerary.getId());

            assertThat(response.bookings()).hasSize(2);
            assertThat(response.totalRefund()).isEqualByComparingTo("0");
            assertThat(trips).allSatisfy(booking -> assertThat(stateOf(booking)).isEqualTo(BookingState.CANCELLED));
            assertThat(itinerary.getStatus()).isEqualTo(ItineraryState.CANCELLED);
            verifyNoInteractions(sender);
        }

        /** Trips already cancelled (one by one) or expired are left as they are and not refunded again. */
        @Test
        void onlyItsActiveBookingsAreCancelled() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);
            Booking cancelled = paid("10.00", IN_THREE_DAYS);
            cancelled.setStatus(bookingStatus(BookingState.CANCELLED));
            Booking expired = unpaid("5.00", IN_THREE_DAYS);
            expired.setStatus(bookingStatus(BookingState.EXPIRED));
            Booking active = paid("20.00", IN_THREE_DAYS);
            itsBookings(itinerary, cancelled, expired, active);
            paidWith(cancelled, active);

            CancellationResponse response = service.cancelItinerary(itinerary.getId());

            assertThat(response.bookings()).extracting(CancelledBooking::id).containsExactly(active.getId());
            verify(sender, times(1)).sendAfterCommit(any());
            verifyRefunded(active, "20.00");
            assertThat(stateOf(expired)).isEqualTo(BookingState.EXPIRED);
            assertThat(itinerary.getStatus()).isEqualTo(ItineraryState.CANCELLED);
        }

        /**
         * The itinerary is under way (a trip started or is over): it is not cancelled whole, so nothing changes. The
         * trips still ahead can be cancelled one by one.
         */
        @ParameterizedTest
        @EnumSource(value = BookingState.class, names = {"CONFIRMED", "COMPLETED"})
        void anItineraryUnderWayIsRefused(BookingState stateOfTheStartedTrip) {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);
            Booking started = paid("10.00", Duration.ofMinutes(-30));
            started.setStatus(bookingStatus(stateOfTheStartedTrip));
            Booking ahead = paid("20.00", IN_THREE_DAYS);
            itsBookings(itinerary, started, ahead);

            assertRefused(() -> service.cancelItinerary(itinerary.getId()));
            assertThat(stateOf(ahead)).isEqualTo(BookingState.CONFIRMED);
            assertThat(itinerary.getStatus()).isEqualTo(ItineraryState.BOOKED);
        }

        /** Every trip already cancelled or expired. */
        @Test
        void anItineraryWithNothingLeftToCancelIsRefused() {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);
            Booking cancelled = paid("10.00", IN_THREE_DAYS);
            cancelled.setStatus(bookingStatus(BookingState.CANCELLED));
            Booking overdue = unpaid("5.00", IN_THREE_DAYS);
            overdue.setCreatedAt(NOW.minus(TIME_TO_PAY).minusSeconds(1));
            itsBookings(itinerary, cancelled, overdue);

            assertRefused(() -> service.cancelItinerary(itinerary.getId()));
        }

        /** A draft is discarded, not cancelled (SCRUM-60); a cancelled itinerary cannot be cancelled again. */
        @ParameterizedTest
        @EnumSource(value = ItineraryState.class, names = {"DRAFT", "CANCELLED"})
        void onlyABookedItineraryCanBeCancelled(ItineraryState state) {
            Itinerary itinerary = itinerary(state);

            assertRefused(() -> service.cancelItinerary(itinerary.getId()));
        }

        @Test
        void anotherTouristsOrUnknownItineraryIsNotFound() {
            UUID unknown = UUID.randomUUID();
            when(itineraries.findByIdAndUserId(unknown, TOURIST_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.cancelItinerary(unknown)).isInstanceOf(ResourceNotFoundException.class);
            verifyNoInteractions(sender);
        }
    }

    /**
     * BR16, pairwise: the 12 cases of the three tests cover every pair of values of {@code pairwise/br16.txt} (of 24
     * combinations): the time before the trip, what is cancelled (one test each) and whether the operator rescheduled
     * the trip (then 100%, SCRUM-55 AC4). The booking costs 20.00; the itinerary's other trip costs 10.00 and leaves in
     * three days.
     */
    @Nested
    class RefundPairwise {

        @ParameterizedTest(name = "{0} before the trip, rescheduled {1}: {2}% ({3})")
        @CsvSource({
            "PT24H,    false, 100, 20.00",
            "PT23H59M, false,  50, 10.00",
            "PT2H,     true,  100, 20.00",
            "PT1H59M,  false,   0,  0.00"
        })
        void aSingleTrip(Duration beforeTheTrip, boolean rescheduled, int percent, BigDecimal refund) {
            Booking booking = mine(paidAndMaybeRescheduled(beforeTheTrip, rescheduled));
            paidWith(booking);

            CancellationResponse response = service.cancelBooking(booking.getId());

            assertThat(response.bookings()).containsExactly(cancelled(booking, percent, refund));
            assertThat(response.totalRefund()).isEqualByComparingTo(refund);
        }

        @ParameterizedTest(name = "{0} before the trip, rescheduled {1}: {2}% ({3})")
        @CsvSource({
            "PT24H,    true,  100, 20.00",
            "PT23H59M, false,  50, 10.00",
            "PT2H,     false,  50, 10.00",
            "PT1H59M,  true,  100, 20.00"
        })
        void oneTripOfAnItinerary(Duration beforeTheTrip, boolean rescheduled, int percent, BigDecimal refund) {
            Booking booking = mine(paidAndMaybeRescheduled(beforeTheTrip, rescheduled));
            Booking other = paid("10.00", IN_THREE_DAYS);
            itsBookings(itinerary(ItineraryState.BOOKED), booking, other);
            paidWith(booking, other);

            CancellationResponse response = service.cancelBooking(booking.getId());

            assertThat(response.bookings()).containsExactly(cancelled(booking, percent, refund));
            assertThat(response.totalRefund()).as("only that trip").isEqualByComparingTo(refund);
            assertThat(stateOf(other)).isEqualTo(BookingState.CONFIRMED);
        }

        @ParameterizedTest(name = "{0} before the trip, rescheduled {1}: {2}% ({3}), {4} with the other trip")
        @CsvSource({
            "PT24H,    false, 100, 20.00, 30.00",
            "PT23H59M, true,  100, 20.00, 30.00",
            "PT2H,     false,  50, 10.00, 20.00",
            "PT1H59M,  false,   0,  0.00, 10.00"
        })
        void aWholeItinerary(Duration beforeTheTrip, boolean rescheduled, int percent, BigDecimal refund,
                BigDecimal total) {
            Itinerary itinerary = itinerary(ItineraryState.BOOKED);
            Booking booking = paidAndMaybeRescheduled(beforeTheTrip, rescheduled);
            Booking other = paid("10.00", IN_THREE_DAYS);
            itsBookings(itinerary, booking, other);
            paidWith(booking, other);

            CancellationResponse response = service.cancelItinerary(itinerary.getId());

            assertThat(response.bookings()).containsExactlyInAnyOrder(cancelled(booking, percent, refund),
                    cancelled(other, 100, new BigDecimal("10.00")));
            assertThat(response.totalRefund()).isEqualByComparingTo(total);
        }

        private static Booking paidAndMaybeRescheduled(Duration departsIn, boolean rescheduled) {
            Booking booking = paid("20.00", departsIn);
            booking.setRescheduledAt(rescheduled ? NOW.minus(Duration.ofDays(1)) : null);
            return booking;
        }

        private static CancelledBooking cancelled(Booking booking, int percent, BigDecimal refund) {
            return new CancelledBooking(booking.getId(), BookingState.CANCELLED, percent, refund);
        }
    }

    // ----- Helpers -----

    /** An unpaid booking of one seat, made a minute ago (within its 15 minutes to pay), on a trip leaving then. */
    private static Booking unpaid(String price, Duration departsIn) {
        Trip trip = new Trip();
        trip.setPrice(new BigDecimal(price));
        trip.setScheduledStart(NOW.plus(departsIn));
        Booking booking = withId(new Booking());
        booking.setTrip(trip);
        booking.setSeats(1);
        booking.setPrice(new BigDecimal(price));
        booking.setStatus(bookingStatus(BookingState.PENDING_PAYMENT));
        booking.setCreatedAt(NOW.minus(Duration.ofMinutes(1)));
        return booking;
    }

    /** A booking paid online (CONFIRMED, with a code), made a while ago. */
    private static Booking paid(String price, Duration departsIn) {
        Booking booking = unpaid(price, departsIn);
        booking.setCreatedAt(NOW.minus(Duration.ofDays(1)));
        booking.setStatus(bookingStatus(BookingState.CONFIRMED));
        booking.setCode("BK-TEST" + booking.getId().toString().substring(0, 4));
        return booking;
    }

    /**
     * The booking, found (and locked) among the tourist's own; for a trip of an itinerary, with the itinerary's other
     * bookings ({@link #itsBookings}).
     */
    private Booking mine(Booking booking) {
        when(bookings.itineraryOf(booking.getId(), TOURIST_ID))
                .thenAnswer(call -> Optional.ofNullable(booking.getItinerary()).map(Itinerary::getId));
        lenient().when(bookings.lockByIdAndTourist(booking.getId(), TOURIST_ID)).thenReturn(Optional.of(booking));
        return booking;
    }

    /** One successful online payment of these bookings, for their total, that Stripe knows as {@link #INTENT_ID}. */
    private Payment paidWith(Booking... paidBookings) {
        Payment payment = withId(new Payment());
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setExternalId(INTENT_ID);
        payment.getBookings().addAll(List.of(paidBookings));
        payment.setAmount(List.of(paidBookings).stream().map(Booking::getPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        for (Booking booking : paidBookings) {
            lenient().when(payments.lockPaymentOfBooking(eq(booking.getId()), any())).thenReturn(Optional.of(payment));
        }
        return payment;
    }

    private Itinerary itinerary(ItineraryState state) {
        Itinerary itinerary = withId(new Itinerary());
        itinerary.setStatus(state);
        itinerary.setSeats(1);
        lenient().when(itineraries.findByIdAndUserId(itinerary.getId(), TOURIST_ID))
                .thenReturn(Optional.of(itinerary));
        return itinerary;
    }

    /** The bookings that booking the itinerary made, one per trip, as found (or locked) by the service. */
    private List<Booking> itsBookings(Itinerary itinerary, Booking... itsBookings) {
        List<Booking> list = List.of(itsBookings);
        list.forEach(booking -> booking.setItinerary(itinerary));
        when(bookings.lockAllOfItinerary(itinerary.getId(), TOURIST_ID)).thenReturn(list);
        return list;
    }

    /** A refund of this amount was recorded for the booking and handed over to be sent after the commit. */
    private void verifyRefunded(Booking booking, String amount) {
        verify(sender).sendAfterCommit(argThat(refund -> refund.getBooking() == booking
                && refund.getAmount().compareTo(new BigDecimal(amount)) == 0));
    }

    private Refund savedRefund() {
        ArgumentCaptor<Refund> saved = ArgumentCaptor.forClass(Refund.class);
        verify(refunds).save(saved.capture());
        return saved.getValue();
    }

    private void assertRefused(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(BusinessRuleException.class).hasMessageMatching("(?s).+");
        verify(sender, never()).sendAfterCommit(any());
        verify(refunds, never()).save(any());
    }

    private static BookingState stateOf(Booking booking) {
        return booking.getStatus().getStatus();
    }
}
