package ua.tqs.joyride.unit.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static ua.tqs.joyride.unit.support.TestEntities.bookingStatus;
import static ua.tqs.joyride.unit.support.TestEntities.company;
import static ua.tqs.joyride.unit.support.TestEntities.withId;
import static ua.tqs.joyride.unit.support.TestEntities.withIdIfMissing;
import static ua.tqs.joyride.unit.support.TestUsers.tourist;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.tourist.PaymentDetailsResponse;
import ua.tqs.joyride.dto.tourist.PaymentRequest;
import ua.tqs.joyride.dto.tourist.PaymentResponse;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentAlloc;
import ua.tqs.joyride.entity.payment.PaymentMethod;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.Tourist;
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
import ua.tqs.joyride.service.payment.PaymentGatewayPort;
import ua.tqs.joyride.service.payment.PaymentGatewayPort.GatewayCharge;
import ua.tqs.joyride.service.payment.PaymentReceiptSender;
import ua.tqs.joyride.service.payment.PaymentService;

/**
 * Paying bookings online (SCRUM-62), with the payment gateway mocked: BR24 (a booking is confirmed only after Stripe
 * reports a successful payment, and a repeated report has no further effect), BR15 (no payment once the 15 minutes
 * to pay are over; a payment reported after them is rejected and refunded) and BR25 (an itinerary is paid in one
 * payment, split by company).
 */
@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final Duration TIME_TO_PAY = Duration.ofMinutes(15);
    private static final UUID TOURIST_ID = UUID.randomUUID();
    private static final String INTENT_ID = "pi_test_1";
    private static final String CLIENT_SECRET = "pi_test_1_secret_test";
    private static final PaymentRequest CARD = new PaymentRequest(PaymentMethodType.CARD);

    @Mock
    private PaymentRepository payments;

    @Mock
    private PaymentAllocRepository allocations;

    @Mock
    private BookingRepository bookings;

    @Mock
    private BookingStatusRepository statuses;

    @Mock
    private ItineraryRepository itineraries;

    @Mock
    private PaymentMethodRepository methods;

    @Mock
    private TouristRepository tourists;

    @Mock
    private PaymentGatewayPort gateway;

    @Mock
    private CurrentUserProvider currentUser;

    @Mock
    private PaymentReceiptSender receipts;

    private final Company riaTours = company("Ria Tours");
    private final Company tukAveiro = company("Tuk Aveiro");
    private final Company costaNovaGo = company("Costa Nova Go");

    private PaymentService service;

    @BeforeEach
    void setUp() {
        lenient().when(currentUser.currentUser()).thenReturn(tourist(TOURIST_ID));
        lenient().when(statuses.findByStatus(any()))
                .thenAnswer(call -> Optional.of(bookingStatus(call.getArgument(0))));
        lenient().when(methods.findByMethod(any())).thenAnswer(call -> Optional.of(method(call.getArgument(0))));
        lenient().when(tourists.getReferenceById(TOURIST_ID)).thenReturn(new Tourist());
        lenient().when(payments.save(any(Payment.class))).thenAnswer(call -> withIdIfMissing(call.getArgument(0)));
        lenient().when(payments.findByBookingsIdAndStatus(any(), any())).thenReturn(List.of());
        lenient().when(gateway.charge(any(), any(), any())).thenReturn(new GatewayCharge(INTENT_ID, CLIENT_SECRET));
        service = new PaymentService(payments, allocations, bookings, statuses, itineraries, methods, tourists,
                gateway, currentUser, receipts, Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE));
    }

    @Nested
    class PayABooking {

        @Test
        void startsAPaymentOfTheBookingsPriceWithTheGateway() {
            Booking booking = myBooking(pending(riaTours, "30.00", NOW));

            PaymentResponse response = service.payBooking(booking.getId(), CARD);

            assertThat(response.id()).isNotNull();
            assertThat(response.amount()).isEqualByComparingTo("30.00");
            assertThat(response.status()).isEqualTo(PaymentStatus.PENDING);
            assertThat(response.clientSecret()).isEqualTo(CLIENT_SECRET);
            verify(gateway).charge(argThat(amount -> amount.compareTo(new BigDecimal("30.00")) == 0),
                    any(), eq(response.id()));
        }

        @Test
        void savesThePaymentOfTheBookingWithStripesIdForIt() {
            Booking booking = myBooking(pending(riaTours, "30.00", NOW));

            service.payBooking(booking.getId(), CARD);

            Payment saved = lastSavedPayment();
            assertThat(saved.getBookings()).containsExactly(booking);
            assertThat(saved.getAmount()).isEqualByComparingTo("30.00");
            assertThat(saved.getStatus()).isEqualTo(PaymentStatus.PENDING);
            assertThat(saved.getMethod().getMethod()).isEqualTo(PaymentMethodType.CARD);
            assertThat(saved.getTourist()).isNotNull();
            assertThat(saved.getCreatedAt()).isEqualTo(NOW);
            assertThat(saved.getExternalId()).isEqualTo(INTENT_ID);
        }

        /** The idempotency key is our payment: asked again for it, Stripe returns the same charge. */
        @Test
        void chargesWithThePaymentAsIdempotencyKey() {
            Booking booking = myBooking(pending(riaTours, "30.00", NOW));

            PaymentResponse response = service.payBooking(booking.getId(), CARD);

            verify(gateway).charge(any(), eq(response.id().toString()), eq(response.id()));
        }

        /** A second click (or a reload) while Stripe has not answered yet: the same payment, never a second one. */
        @Test
        void reusesAPaymentOfTheBookingThatIsStillWaitingForStripe() {
            Booking booking = myBooking(pending(riaTours, "30.00", NOW.minus(Duration.ofMinutes(2))));
            Payment started = payment(PaymentStatus.PENDING, booking);
            when(payments.findByBookingsIdAndStatus(booking.getId(), PaymentStatus.PENDING))
                    .thenReturn(List.of(started));

            PaymentResponse response = service.payBooking(booking.getId(), CARD);

            assertThat(response.id()).isEqualTo(started.getId());
            assertThat(response.clientSecret()).isEqualTo(CLIENT_SECRET);
            verify(payments, never()).save(any());
            verify(gateway).charge(any(), eq(started.getId().toString()), eq(started.getId()));
        }

        /** SCRUM-445: seats were added after the payment started, so the new price is charged, not the old one. */
        @Test
        void doesNotReuseAPaymentOfTheBookingsOldPrice() {
            Booking booking = myBooking(pending(riaTours, "9.00", NOW));
            Payment started = payment(PaymentStatus.PENDING, booking);
            booking.setPrice(new BigDecimal("36.00"));
            when(payments.findByBookingsIdAndStatus(booking.getId(), PaymentStatus.PENDING))
                    .thenReturn(List.of(started));

            PaymentResponse response = service.payBooking(booking.getId(), CARD);

            assertThat(response.id()).isNotEqualTo(started.getId());
            assertThat(response.amount()).isEqualByComparingTo("36.00");
            verify(gateway).charge(argThat(amount -> amount.compareTo(new BigDecimal("36.00")) == 0),
                    eq(response.id().toString()), eq(response.id()));
        }

        /** SCRUM-445: a second click after the price changed reuses the payment of the new price, never a third. */
        @Test
        void reusesThePaymentOfTheNewPriceWhenAnOldOneIsStillWaiting() {
            Booking booking = myBooking(pending(riaTours, "9.00", NOW));
            Payment ofOldPrice = payment(PaymentStatus.PENDING, booking);
            booking.setPrice(new BigDecimal("36.00"));
            Payment ofNewPrice = payment(PaymentStatus.PENDING, booking);
            when(payments.findByBookingsIdAndStatus(booking.getId(), PaymentStatus.PENDING))
                    .thenReturn(List.of(ofOldPrice, ofNewPrice));

            PaymentResponse response = service.payBooking(booking.getId(), CARD);

            assertThat(response.id()).isEqualTo(ofNewPrice.getId());
            verify(payments, never()).save(any());
        }

        @Test
        void anotherTouristsOrUnknownBookingIsNotFound() {
            UUID unknown = UUID.randomUUID();
            when(bookings.findByIdAndTouristUserId(unknown, TOURIST_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.payBooking(unknown, CARD)).isInstanceOf(ResourceNotFoundException.class);
            verifyNoInteractions(gateway);
        }

        /** AC4 and BR24: an expired, cancelled or already paid booking cannot be paid. */
        @ParameterizedTest
        @EnumSource(value = BookingState.class, names = "PENDING_PAYMENT", mode = EnumSource.Mode.EXCLUDE)
        void aBookingThatIsNotWaitingForPaymentCannotBePaid(BookingState state) {
            Booking booking = myBooking(pending(riaTours, "30.00", NOW));
            booking.getStatus().setStatus(state);

            assertRefusedWithoutCharging(() -> service.payBooking(booking.getId(), CARD));
        }

        /** BR15: at 14:59 the booking can still be paid. */
        @Test
        void canBePaidJustBeforeTheHoldExpires() {
            Booking booking = myBooking(pending(riaTours, "30.00", NOW.minus(TIME_TO_PAY).plusSeconds(1)));

            assertThat(service.payBooking(booking.getId(), CARD).status()).isEqualTo(PaymentStatus.PENDING);
        }

        /** BR15: at 15:01 the hold is over, even if the expiry job has not marked the booking yet. */
        @Test
        void cannotBePaidOnceTheHoldExpiredAndTheBookingExpires() {
            Booking booking = myBooking(pending(riaTours, "30.00", NOW.minus(TIME_TO_PAY).minusSeconds(1)));

            assertRefusedWithoutCharging(() -> service.payBooking(booking.getId(), CARD));
            assertThat(booking.getStatus().getStatus()).isEqualTo(BookingState.EXPIRED);
        }

        /** Paying in person is another story (US17): this payment is online only. */
        @ParameterizedTest
        @EnumSource(value = PaymentMethodType.class, names = {"CASH", "CARD_IN_PERSON"})
        void anInPersonMethodIsRefused(PaymentMethodType method) {
            Booking booking = myBooking(pending(riaTours, "30.00", NOW));

            assertRefusedWithoutCharging(() -> service.payBooking(booking.getId(), new PaymentRequest(method)));
        }

        @Test
        void mbWayIsAnOnlineMethod() {
            Booking booking = myBooking(pending(riaTours, "30.00", NOW));

            service.payBooking(booking.getId(), new PaymentRequest(PaymentMethodType.MB_WAY));

            assertThat(lastSavedPayment().getMethod().getMethod()).isEqualTo(PaymentMethodType.MB_WAY);
        }
    }

    @Nested
    class PayAnItinerary {

        /** AC5 and BR25: every booking of the itinerary, in one payment of their total. */
        @Test
        void paysEveryBookingOfTheItineraryInOnePayment() {
            Itinerary itinerary = myItinerary(ItineraryState.BOOKED);
            List<Booking> itsBookings = itineraryBookings(itinerary, pending(riaTours, "2.00", NOW),
                    pending(tukAveiro, "3.33", NOW), pending(riaTours, "1.33", NOW),
                    pending(costaNovaGo, "3.34", NOW));

            PaymentResponse response = service.payItinerary(itinerary.getId(), CARD);

            assertThat(response.amount()).isEqualByComparingTo("10.00");
            assertThat(lastSavedPayment().getBookings()).containsExactlyInAnyOrderElementsOf(itsBookings);
            verify(gateway, times(1)).charge(argThat(amount -> amount.compareTo(new BigDecimal("10.00")) == 0),
                    eq(response.id().toString()), eq(response.id()));
        }

        @Test
        void anotherTouristsOrUnknownItineraryIsNotFound() {
            UUID unknown = UUID.randomUUID();
            when(itineraries.findByIdAndUserId(unknown, TOURIST_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.payItinerary(unknown, CARD))
                    .isInstanceOf(ResourceNotFoundException.class);
            verifyNoInteractions(gateway);
        }

        /** Only a BOOKED itinerary can be paid; a cancelled one no longer is (SCRUM-61). */
        @ParameterizedTest
        @EnumSource(value = ItineraryState.class, names = {"DRAFT", "CANCELLED"})
        void anItineraryThatIsNotBookedCannotBePaid(ItineraryState state) {
            Itinerary itinerary = myItinerary(state);

            assertRefusedWithoutCharging(() -> service.payItinerary(itinerary.getId(), CARD));
        }

        /** All or nothing: one booking past its hold and the itinerary cannot be paid (BR15). */
        @Test
        void cannotBePaidWhenOneOfItsBookingsExpired() {
            Itinerary itinerary = myItinerary(ItineraryState.BOOKED);
            Booking expired = pending(tukAveiro, "3.33", NOW.minus(TIME_TO_PAY).minusSeconds(1));
            itineraryBookings(itinerary, pending(riaTours, "2.00", NOW), expired);

            assertRefusedWithoutCharging(() -> service.payItinerary(itinerary.getId(), CARD));
        }

        @Test
        void cannotBePaidWhenOneOfItsBookingsIsNotWaitingForPayment() {
            Itinerary itinerary = myItinerary(ItineraryState.BOOKED);
            Booking paid = pending(tukAveiro, "3.33", NOW);
            paid.getStatus().setStatus(BookingState.CONFIRMED);
            itineraryBookings(itinerary, pending(riaTours, "2.00", NOW), paid);

            assertRefusedWithoutCharging(() -> service.payItinerary(itinerary.getId(), CARD));
        }

        @Test
        void anItineraryWithoutBookingsCannotBePaid() {
            Itinerary itinerary = myItinerary(ItineraryState.BOOKED);
            itineraryBookings(itinerary);

            assertRefusedWithoutCharging(() -> service.payItinerary(itinerary.getId(), CARD));
        }

        /** SCRUM-61: a trip cancelled in the cart is neither charged nor needed; the others are paid in one step. */
        @Test
        void paysOnlyTheTripsThatWereNotCancelled() {
            Itinerary itinerary = myItinerary(ItineraryState.BOOKED);
            Booking cancelled = cancelled(pending(riaTours, "2.00", NOW));
            Booking left = pending(tukAveiro, "3.33", NOW);
            itineraryBookings(itinerary, cancelled, left);

            PaymentResponse response = service.payItinerary(itinerary.getId(), CARD);

            assertThat(response.amount()).isEqualByComparingTo("3.33");
            assertThat(lastSavedPayment().getBookings()).containsExactly(left);
            assertThat(cancelled.getStatus().getStatus()).isEqualTo(BookingState.CANCELLED);
        }

        /** SCRUM-61: every trip was cancelled one by one, so there is nothing to pay. */
        @Test
        void anItineraryWhoseTripsWereAllCancelledCannotBePaid() {
            Itinerary itinerary = myItinerary(ItineraryState.BOOKED);
            itineraryBookings(itinerary, cancelled(pending(riaTours, "2.00", NOW)),
                    cancelled(pending(tukAveiro, "3.33", NOW)));

            assertRefusedWithoutCharging(() -> service.payItinerary(itinerary.getId(), CARD));
        }
    }

    /** The cart (SCRUM-62): bookings of single trips and whole itineraries, in one payment. */
    @Nested
    class PayTheCart {

        @Test
        void paysSingleTripsAndAWholeItineraryInOnePayment() {
            Booking canal = pending(riaTours, "10.00", NOW);
            Booking tuktuk = pending(tukAveiro, "5.00", NOW);
            Itinerary itinerary = itinerary();
            List<Booking> itsBookings = itineraryBookings(itinerary, pending(riaTours, "2.00", NOW),
                    pending(costaNovaGo, "3.33", NOW));
            List<Booking> cart = List.of(canal, itsBookings.get(0), itsBookings.get(1), tuktuk);
            myBookings(cart);

            PaymentResponse response = service.payBookings(ids(cart), PaymentMethodType.CARD);

            assertThat(response.amount()).isEqualByComparingTo("20.33");
            assertThat(lastSavedPayment().getBookings()).containsExactlyElementsOf(cart);
            verify(gateway, times(1)).charge(argThat(amount -> amount.compareTo(new BigDecimal("20.33")) == 0),
                    eq(response.id().toString()), eq(response.id()));
        }

        /** BR25: an itinerary is paid in one step, never trip by trip. */
        @Test
        void partOfAnItineraryCannotBePaid() {
            List<Booking> itsBookings = itineraryBookings(itinerary(), pending(riaTours, "2.00", NOW),
                    pending(tukAveiro, "3.33", NOW));
            List<Booking> cart = List.of(itsBookings.get(0));
            myBookings(cart);
            List<UUID> ids = ids(cart);

            assertRefusedWithoutCharging(() -> service.payBookings(ids, PaymentMethodType.CARD));
        }

        @Test
        void aBookingThatIsNotMineIsNotFound() {
            Booking mine = pending(riaTours, "10.00", NOW);
            myBookings(List.of(mine));
            List<UUID> ids = List.of(mine.getId(), UUID.randomUUID());
            when(bookings.findByIdInAndTouristUserId(ids, TOURIST_ID)).thenReturn(List.of(mine));

            assertThatThrownBy(() -> service.payBookings(ids, PaymentMethodType.CARD))
                    .isInstanceOf(ResourceNotFoundException.class);
            verifyNoInteractions(gateway);
        }

        @Test
        void theSameBookingTwiceIsPaidOnce() {
            Booking canal = pending(riaTours, "10.00", NOW);
            myBookings(List.of(canal));

            PaymentResponse response = service.payBookings(List.of(canal.getId(), canal.getId()),
                    PaymentMethodType.CARD);

            assertThat(response.amount()).isEqualByComparingTo("10.00");
            assertThat(lastSavedPayment().getBookings()).containsExactly(canal);
        }

        /** SCRUM-61: the trips left of an itinerary, without the one cancelled in the cart, are its whole. */
        @Test
        void paysTheTripsLeftOfAnItineraryWithoutTheCancelledOne() {
            List<Booking> itsBookings = itineraryBookings(itinerary(), cancelled(pending(riaTours, "2.00", NOW)),
                    pending(tukAveiro, "3.33", NOW), pending(costaNovaGo, "1.00", NOW));
            List<Booking> cart = List.of(itsBookings.get(1), itsBookings.get(2));
            myBookings(cart);

            PaymentResponse response = service.payBookings(ids(cart), PaymentMethodType.CARD);

            assertThat(response.amount()).isEqualByComparingTo("4.33");
            assertThat(lastSavedPayment().getBookings()).containsExactlyElementsOf(cart);
        }

        /** SCRUM-61: a cancelled trip does not count, but the itinerary's other trips still go together (BR25). */
        @Test
        void partOfTheTripsLeftOfAnItineraryCannotBePaid() {
            List<Booking> itsBookings = itineraryBookings(itinerary(), cancelled(pending(riaTours, "2.00", NOW)),
                    pending(tukAveiro, "3.33", NOW), pending(costaNovaGo, "1.00", NOW));
            List<Booking> cart = List.of(itsBookings.get(1));
            myBookings(cart);
            List<UUID> ids = ids(cart);

            assertRefusedWithoutCharging(() -> service.payBookings(ids, PaymentMethodType.CARD));
        }

        /** BR15: one booking past its hold and the cart cannot be paid; nothing is charged. */
        @Test
        void oneExpiredBookingRefusesTheWholeCart() {
            Booking inTime = pending(riaTours, "10.00", NOW);
            Booking expired = pending(tukAveiro, "5.00", NOW.minus(TIME_TO_PAY).minusSeconds(1));
            List<Booking> cart = List.of(inTime, expired);
            myBookings(cart);
            List<UUID> ids = ids(cart);

            assertRefusedWithoutCharging(() -> service.payBookings(ids, PaymentMethodType.CARD));
            assertThat(expired.getStatus().getStatus()).isEqualTo(BookingState.EXPIRED);
        }

        @Test
        void anInPersonMethodIsRefused() {
            Booking canal = pending(riaTours, "10.00", NOW);
            List<UUID> ids = List.of(canal.getId());

            assertRefusedWithoutCharging(() -> service.payBookings(ids, PaymentMethodType.CASH));
        }

        /** Checkout clicked twice: the payment of the same bookings still waiting for Stripe is reused. */
        @Test
        void reusesThePaymentOfTheSameBookings() {
            Booking canal = pending(riaTours, "10.00", NOW);
            Booking tuktuk = pending(tukAveiro, "5.00", NOW);
            List<Booking> cart = List.of(canal, tuktuk);
            myBookings(cart);
            Payment started = payment(PaymentStatus.PENDING, canal, tuktuk);
            when(payments.findByBookingsIdAndStatus(canal.getId(), PaymentStatus.PENDING))
                    .thenReturn(List.of(started));

            PaymentResponse response = service.payBookings(ids(cart), PaymentMethodType.CARD);

            assertThat(response.id()).isEqualTo(started.getId());
            verify(payments, never()).save(any());
        }

        /** A payment of only some of the cart's bookings is not reused: the cart gets its own payment. */
        @Test
        void doesNotReuseAPaymentOfOtherBookings() {
            Booking canal = pending(riaTours, "10.00", NOW);
            Booking tuktuk = pending(tukAveiro, "5.00", NOW);
            List<Booking> cart = List.of(canal, tuktuk);
            myBookings(cart);
            Payment ofCanalOnly = payment(PaymentStatus.PENDING, canal);
            when(payments.findByBookingsIdAndStatus(canal.getId(), PaymentStatus.PENDING))
                    .thenReturn(List.of(ofCanalOnly));

            PaymentResponse response = service.payBookings(ids(cart), PaymentMethodType.CARD);

            assertThat(response.id()).isNotEqualTo(ofCanalOnly.getId());
            assertThat(response.amount()).isEqualByComparingTo("15.00");
        }

        private Itinerary itinerary() {
            Itinerary itinerary = withId(new Itinerary());
            itinerary.setStatus(ItineraryState.BOOKED);
            return itinerary;
        }

        /** These bookings are found among the tourist's own. */
        private void myBookings(List<Booking> mine) {
            lenient().when(bookings.findByIdInAndTouristUserId(ids(mine), TOURIST_ID)).thenReturn(mine);
        }

        private static List<UUID> ids(List<Booking> list) {
            return list.stream().map(Booking::getId).distinct().toList();
        }
    }

    /** The payment page asks for its payment until Stripe's report has confirmed the bookings. */
    @Nested
    class ReadAPayment {

        @Test
        void answersMyPaymentWithItsBookingsInTheOrderOfTheirTrips() {
            Booking later = pending(riaTours, "10.00", NOW);
            later.getTrip().setTitle("Sunset canal");
            later.getTrip().setScheduledStart(NOW.plus(Duration.ofHours(5)));
            Booking sooner = pending(tukAveiro, "5.00", NOW);
            sooner.getTrip().setTitle("Old town tuktuk");
            sooner.getTrip().setScheduledStart(NOW.plus(Duration.ofHours(2)));
            sooner.getStatus().setStatus(BookingState.CONFIRMED);
            sooner.setCode("BK-ABCD2345");
            Payment payment = payment(PaymentStatus.SUCCEEDED, later, sooner);
            when(payments.findByIdAndTouristUserId(payment.getId(), TOURIST_ID)).thenReturn(Optional.of(payment));

            PaymentDetailsResponse details = service.getPayment(payment.getId());

            assertThat(details.id()).isEqualTo(payment.getId());
            assertThat(details.amount()).isEqualByComparingTo("15.00");
            assertThat(details.status()).isEqualTo(PaymentStatus.SUCCEEDED);
            assertThat(details.bookings()).extracting(PaymentDetailsResponse.PaidBooking::tripTitle)
                    .containsExactly("Old town tuktuk", "Sunset canal");
            assertThat(details.bookings().get(0).code()).isEqualTo("BK-ABCD2345");
            assertThat(details.bookings().get(0).status()).isEqualTo(BookingState.CONFIRMED);
            assertThat(details.bookings().get(0).startTime()).isEqualTo(NOW.plus(Duration.ofHours(2)));
            assertThat(details.bookings().get(0).price()).isEqualByComparingTo("5.00");
            assertThat(details.bookings().get(1).code()).isNull();
        }

        @Test
        void anotherTouristsOrUnknownPaymentIsNotFound() {
            UUID unknown = UUID.randomUUID();
            when(payments.findByIdAndTouristUserId(unknown, TOURIST_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getPayment(unknown)).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    class StripeReportsASuccessfulPayment {

        /** AC1 and BR24. */
        @Test
        void confirmsTheBookingWithACode() {
            Booking booking = pending(riaTours, "30.00", NOW.minus(Duration.ofMinutes(5)));
            Payment payment = lockedPayment(PaymentStatus.PENDING, booking);

            service.paymentConfirmed(payment.getId());

            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
            assertThat(booking.getStatus().getStatus()).isEqualTo(BookingState.CONFIRMED);
            assertThat(booking.getCode()).isNotBlank();
            verify(gateway, never()).refund(any(), any(), any());
        }

        /** SCRUM-279: a successful payment's receipt is emailed. */
        @Test
        void asksForItsReceiptToBeEmailed() {
            Payment payment = lockedPayment(PaymentStatus.PENDING, pending(riaTours, "30.00", NOW));

            service.paymentConfirmed(payment.getId());

            verify(receipts).sendAfterCommit(payment);
        }

        /** SCRUM-279: a payment refunded because it came too late bought nothing, so it has no receipt. */
        @Test
        void aRejectedPaymentHasNoReceipt() {
            Payment payment = lockedPayment(PaymentStatus.PENDING,
                    pending(riaTours, "30.00", NOW.minus(TIME_TO_PAY).minusSeconds(1)));

            service.paymentConfirmed(payment.getId());

            verifyNoInteractions(receipts);
        }

        /** SCRUM-72 AC1, AC5: the revenue dashboard counts a payment on the day Stripe confirmed it. */
        @Test
        void recordsWhenThePaymentWasConfirmed() {
            Booking booking = pending(riaTours, "30.00", NOW.minus(Duration.ofMinutes(5)));
            Payment payment = lockedPayment(PaymentStatus.PENDING, booking);

            service.paymentConfirmed(payment.getId());

            assertThat(payment.getConfirmedAt()).isEqualTo(NOW);
        }

        /** SCRUM-72 AC7: a payment refunded because its hold expired was never revenue. */
        @Test
        void aRejectedPaymentIsNeverConfirmed() {
            Booking booking = pending(riaTours, "30.00", NOW.minus(TIME_TO_PAY).minusSeconds(1));
            Payment payment = lockedPayment(PaymentStatus.PENDING, booking);

            service.paymentConfirmed(payment.getId());

            assertThat(payment.getConfirmedAt()).isNull();
        }

        /** BR25: what each company gets is recorded, and it adds up to the amount paid. */
        @Test
        void recordsThePartOfEachCompany() {
            Booking canal = pending(riaTours, "2.00", NOW);
            Booking tuktuk = pending(tukAveiro, "3.33", NOW);
            Payment payment = lockedPayment(PaymentStatus.PENDING, canal, tuktuk);

            service.paymentConfirmed(payment.getId());

            List<PaymentAlloc> saved = savedAllocations();
            assertThat(saved).extracting(PaymentAlloc::getCompany).containsExactlyInAnyOrder(riaTours, tukAveiro);
            assertThat(saved.stream().map(PaymentAlloc::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add))
                    .isEqualByComparingTo("5.33");
        }

        /** AC5: one payment confirms every booking of the itinerary, each with its own code. */
        @Test
        void confirmsEveryBookingOfTheItineraryWithDifferentCodes() {
            Booking first = pending(riaTours, "2.00", NOW);
            Booking second = pending(tukAveiro, "3.33", NOW);
            Booking third = pending(costaNovaGo, "3.34", NOW);
            Payment payment = lockedPayment(PaymentStatus.PENDING, first, second, third);

            service.paymentConfirmed(payment.getId());

            assertThat(List.of(first, second, third)).allSatisfy(booking ->
                    assertThat(booking.getStatus().getStatus()).isEqualTo(BookingState.CONFIRMED));
            assertThat(List.of(first.getCode(), second.getCode(), third.getCode())).doesNotHaveDuplicates();
        }

        /** AC3 and BR24: the same report twice confirms once; nothing is allocated (or charged) twice. */
        @Test
        void aRepeatedReportHasNoFurtherEffect() {
            Booking booking = pending(riaTours, "30.00", NOW);
            Payment payment = lockedPayment(PaymentStatus.PENDING, booking);

            service.paymentConfirmed(payment.getId());
            String code = booking.getCode();
            service.paymentConfirmed(payment.getId());

            assertThat(booking.getCode()).isEqualTo(code);
            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
            verify(allocations, times(1)).saveAll(anyList());
            verify(receipts, times(1)).sendAfterCommit(payment);
            verify(gateway, never()).refund(any(), any(), any());
            verify(gateway, never()).charge(any(), any(), any());
        }

        /** A report about a payment already refunded changes nothing either. */
        @Test
        void aRefundedPaymentStaysRefunded() {
            Booking booking = pending(riaTours, "30.00", NOW);
            booking.getStatus().setStatus(BookingState.EXPIRED);
            Payment payment = lockedPayment(PaymentStatus.REFUNDED, booking);

            service.paymentConfirmed(payment.getId());

            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
            verifyNoInteractions(gateway, allocations);
        }

        /** Stripe can take the money after reporting a failure (e.g. a retry on its page): it is never ignored. */
        @Test
        void aFailedPaymentThatSucceedsLaterStillConfirmsTheBooking() {
            Booking booking = pending(riaTours, "30.00", NOW);
            Payment payment = lockedPayment(PaymentStatus.FAILED, booking);

            service.paymentConfirmed(payment.getId());

            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
            assertThat(booking.getStatus().getStatus()).isEqualTo(BookingState.CONFIRMED);
        }

        /** AC4 and BR15: reported at 15:01, the booking is not confirmed and the money goes back. */
        @Test
        void aPaymentReportedAfterTheHoldExpiredIsRejectedAndRefunded() {
            Booking booking = pending(riaTours, "30.00", NOW.minus(TIME_TO_PAY).minusSeconds(1));
            Payment payment = lockedPayment(PaymentStatus.PENDING, booking);

            service.paymentConfirmed(payment.getId());

            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
            assertThat(booking.getStatus().getStatus()).isEqualTo(BookingState.EXPIRED);
            assertThat(booking.getCode()).isNull();
            verifyRefunded(payment);
            verifyNoInteractions(allocations);
        }

        /** SCRUM-445: the money paid is no longer the booking's price: it goes back, and the booking can be paid. */
        @Test
        void aPaymentOfTheBookingsOldPriceIsRefundedAndTheBookingStillWaits() {
            Booking booking = pending(riaTours, "9.00", NOW);
            Payment payment = lockedPayment(PaymentStatus.PENDING, booking);
            booking.setPrice(new BigDecimal("36.00"));

            service.paymentConfirmed(payment.getId());

            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
            assertThat(booking.getStatus().getStatus()).isEqualTo(BookingState.PENDING_PAYMENT);
            assertThat(booking.getCode()).isNull();
            verifyRefunded(payment);
            verifyNoInteractions(allocations, receipts);
        }

        /** BR15: reported at 14:59, it is still in time. */
        @Test
        void aPaymentReportedJustBeforeTheHoldExpiresConfirmsTheBooking() {
            Booking booking = pending(riaTours, "30.00", NOW.minus(TIME_TO_PAY).plusSeconds(1));
            Payment payment = lockedPayment(PaymentStatus.PENDING, booking);

            service.paymentConfirmed(payment.getId());

            assertThat(booking.getStatus().getStatus()).isEqualTo(BookingState.CONFIRMED);
            verify(gateway, never()).refund(any(), any(), any());
        }

        /** The expiry job already marked the booking EXPIRED: same as above. */
        @Test
        void aPaymentOfAnExpiredBookingIsRefunded() {
            Booking booking = pending(riaTours, "30.00", NOW.minus(Duration.ofHours(1)));
            booking.getStatus().setStatus(BookingState.EXPIRED);
            Payment payment = lockedPayment(PaymentStatus.PENDING, booking);

            service.paymentConfirmed(payment.getId());

            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
            assertThat(booking.getStatus().getStatus()).isEqualTo(BookingState.EXPIRED);
            verifyRefunded(payment);
        }

        /** Two payments of the same booking both succeed: the second one is given back, never charged twice. */
        @Test
        void aSecondPaymentOfAnAlreadyConfirmedBookingIsRefunded() {
            Booking booking = pending(riaTours, "30.00", NOW);
            booking.getStatus().setStatus(BookingState.CONFIRMED);
            booking.setCode("BK-PAID");
            Payment second = lockedPayment(PaymentStatus.PENDING, booking);

            service.paymentConfirmed(second.getId());

            assertThat(second.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
            assertThat(booking.getStatus().getStatus()).isEqualTo(BookingState.CONFIRMED);
            assertThat(booking.getCode()).isEqualTo("BK-PAID");
            verifyRefunded(second);
        }

        /** All or nothing: one booking of the itinerary can no longer be confirmed, so none is. */
        @Test
        void anItineraryPaymentIsRefundedWholeWhenOneBookingCannotBeConfirmed() {
            Booking inTime = pending(riaTours, "2.00", NOW);
            Booking expired = pending(tukAveiro, "3.33", NOW.minus(Duration.ofHours(1)));
            expired.getStatus().setStatus(BookingState.EXPIRED);
            Payment payment = lockedPayment(PaymentStatus.PENDING, inTime, expired);

            service.paymentConfirmed(payment.getId());

            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
            assertThat(inTime.getStatus().getStatus()).isNotEqualTo(BookingState.CONFIRMED);
            assertThat(inTime.getCode()).isNull();
            verifyRefunded(payment);
            verifyNoInteractions(allocations);
        }

        /** Not ours (e.g. another environment's): ignored, so Stripe stops sending it. */
        @Test
        void anUnknownPaymentIsIgnored() {
            UUID unknown = UUID.randomUUID();
            when(payments.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

            assertThatCode(() -> service.paymentConfirmed(unknown)).doesNotThrowAnyException();
            verifyNoInteractions(gateway, allocations);
        }
    }

    @Nested
    class StripeReportsAFailedPayment {

        /** AC2 and BR24: the booking stays waiting for payment, so the tourist can try again. */
        @Test
        void theBookingStaysPendingPayment() {
            Booking booking = pending(riaTours, "30.00", NOW);
            Payment payment = lockedPayment(PaymentStatus.PENDING, booking);

            service.paymentFailed(payment.getId());

            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
            assertThat(booking.getStatus().getStatus()).isEqualTo(BookingState.PENDING_PAYMENT);
            assertThat(booking.getCode()).isNull();
            verifyNoInteractions(gateway, allocations);
        }

        /** After a failure, a new attempt starts a new payment (with a new idempotency key). */
        @Test
        void theTouristCanTryAgainWithANewPayment() {
            Booking booking = myBooking(pending(riaTours, "30.00", NOW));
            Payment failed = lockedPayment(PaymentStatus.PENDING, booking);
            service.paymentFailed(failed.getId());

            PaymentResponse retry = service.payBooking(booking.getId(), CARD);

            assertThat(retry.id()).isNotEqualTo(failed.getId());
            verify(gateway).charge(any(), eq(retry.id().toString()), eq(retry.id()));
        }

        /** A late failure report of a payment that already succeeded does not undo it. */
        @Test
        void aSucceededPaymentStaysSucceeded() {
            Booking booking = pending(riaTours, "30.00", NOW);
            booking.getStatus().setStatus(BookingState.CONFIRMED);
            Payment payment = lockedPayment(PaymentStatus.SUCCEEDED, booking);

            service.paymentFailed(payment.getId());

            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
            assertThat(booking.getStatus().getStatus()).isEqualTo(BookingState.CONFIRMED);
        }

        @Test
        void anUnknownPaymentIsIgnored() {
            UUID unknown = UUID.randomUUID();
            when(payments.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

            assertThatCode(() -> service.paymentFailed(unknown)).doesNotThrowAnyException();
        }
    }

    // ----- Helpers -----

    /** An unpaid booking of the tourist, made at this instant (its 15 minutes to pay start there, BR15). */
    private static Booking pending(Company company, String price, Instant createdAt) {
        Trip trip = new Trip();
        trip.setCompany(company);
        trip.setPrice(new BigDecimal(price));
        Booking booking = withId(new Booking());
        booking.setTrip(trip);
        booking.setSeats(1);
        booking.setPrice(new BigDecimal(price));
        booking.setStatus(bookingStatus(BookingState.PENDING_PAYMENT));
        booking.setCreatedAt(createdAt);
        return booking;
    }

    /** The booking, cancelled by the tourist (SCRUM-61). */
    private static Booking cancelled(Booking booking) {
        booking.setStatus(bookingStatus(BookingState.CANCELLED));
        return booking;
    }

    /** The booking, found among the tourist's own. */
    private Booking myBooking(Booking booking) {
        lenient().when(bookings.findByIdAndTouristUserId(booking.getId(), TOURIST_ID))
                .thenReturn(Optional.of(booking));
        return booking;
    }

    private Itinerary myItinerary(ItineraryState state) {
        Itinerary itinerary = withId(new Itinerary());
        itinerary.setStatus(state);
        itinerary.setSeats(1);
        when(itineraries.findByIdAndUserId(itinerary.getId(), TOURIST_ID)).thenReturn(Optional.of(itinerary));
        return itinerary;
    }

    private List<Booking> itineraryBookings(Itinerary itinerary, Booking... itsBookings) {
        List<Booking> list = List.of(itsBookings);
        list.forEach(booking -> booking.setItinerary(itinerary));
        when(bookings.findByItineraryIdAndTouristUserId(itinerary.getId(), TOURIST_ID)).thenReturn(list);
        return list;
    }

    /** A payment of these bookings, for their total, that Stripe knows as {@link #INTENT_ID}. */
    private static Payment payment(PaymentStatus status, Booking... paid) {
        Payment payment = withId(new Payment());
        payment.setStatus(status);
        payment.setExternalId(INTENT_ID);
        payment.setMethod(method(PaymentMethodType.CARD));
        payment.getBookings().addAll(List.of(paid));
        payment.setAmount(List.of(paid).stream().map(Booking::getPrice).reduce(BigDecimal.ZERO, BigDecimal::add));
        return payment;
    }

    /** A payment that the webhook finds (and locks) by its id. */
    private Payment lockedPayment(PaymentStatus status, Booking... paid) {
        Payment payment = payment(status, paid);
        when(payments.findByIdForUpdate(payment.getId())).thenReturn(Optional.of(payment));
        return payment;
    }

    private Payment lastSavedPayment() {
        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(payments, times(1)).save(saved.capture());
        return saved.getValue();
    }

    @SuppressWarnings("unchecked")
    private List<PaymentAlloc> savedAllocations() {
        ArgumentCaptor<Iterable<PaymentAlloc>> saved = ArgumentCaptor.forClass(Iterable.class);
        verify(allocations).saveAll(saved.capture());
        List<PaymentAlloc> list = new ArrayList<>();
        saved.getValue().forEach(list::add);
        return list;
    }

    /** The whole amount given back, once (its idempotency key is the payment's). */
    private void verifyRefunded(Payment payment) {
        verify(gateway).refund(eq(INTENT_ID),
                argThat(amount -> amount.compareTo(payment.getAmount()) == 0),
                eq("refund-" + payment.getId()));
    }

    private void assertRefusedWithoutCharging(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(BusinessRuleException.class).hasMessageMatching("(?s).+");
        verify(gateway, never()).charge(any(), any(), any());
        verify(payments, never()).save(any());
    }

    private static PaymentMethod method(PaymentMethodType type) {
        PaymentMethod method = new PaymentMethod();
        method.setMethod(type);
        return method;
    }
}
