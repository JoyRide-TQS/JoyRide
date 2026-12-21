package ua.tqs.joyride.unit.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static ua.tqs.joyride.unit.support.TestEntities.bookingStatus;
import static ua.tqs.joyride.unit.support.TestEntities.tripStatus;
import static ua.tqs.joyride.unit.support.TestEntities.vehicle;
import static ua.tqs.joyride.unit.support.TestEntities.vehicleType;
import static ua.tqs.joyride.unit.support.TestEntities.withId;
import static ua.tqs.joyride.unit.support.TestUsers.tourist;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.BookingPayment;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.ChargeEntry;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.ChargeType;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.DashboardBooking;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.DashboardItinerary;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.TripProgress;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse.VehiclePosition;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentAlloc;
import ua.tqs.joyride.entity.payment.PaymentMethod;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.payment.Refund;
import ua.tqs.joyride.entity.payment.RefundStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.payment.RefundRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.tourist.DashboardService;

/**
 * The tourist's dashboard (SCRUM-68), with the repositories mocked. Bookings part: the paid trips the tourist will take
 * ("active": CONFIRMED, soonest first) and took ("past": COMPLETED, most recent first), each with its share of the
 * payment that paid it and whether it can be cancelled now (BR16); unpaid, expired and cancelled bookings are not
 * listed. Payments and charges part: the tourist's payments and refunds, newest first, and the total spent. Only the
 * logged-in tourist's data is asked for.
 */
@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final UUID TOURIST_ID = UUID.randomUUID();
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    @Mock
    private PaymentAllocRepository allocations;

    @Mock
    private PaymentRepository payments;

    @Mock
    private RefundRepository refunds;

    @Mock
    private CurrentUserProvider currentUser;

    private DashboardService service;

    /**
     * Strict stubs: each repository is asked with the logged-in tourist's id, or the stub does not answer and the test
     * fails; another tourist's data cannot be asked for.
     */
    @BeforeEach
    void setUp() {
        when(currentUser.currentUser()).thenReturn(tourist(TOURIST_ID));
        when(allocations.findShownOfTourist(TOURIST_ID)).thenReturn(List.of());
        when(payments.findChargedOfTourist(TOURIST_ID)).thenReturn(List.of());
        when(refunds.findAllOfTourist(TOURIST_ID)).thenReturn(List.of());
        service = new DashboardService(allocations, payments, refunds, currentUser,
                Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE));
    }

    /** AC3: an empty state, not an error. */
    @Test
    void isEmptyForATouristWithNothing() {
        TouristDashboardResponse dashboard = service.dashboard();

        assertThat(dashboard.bookings().active()).isEmpty();
        assertThat(dashboard.bookings().past()).isEmpty();
        assertThat(dashboard.bookings().itineraries()).isEmpty();
        assertThat(dashboard.charges().entries()).isEmpty();
        assertThat(dashboard.charges().totalSpent()).isEqualTo(ZERO);
        verify(allocations).findShownOfTourist(TOURIST_ID);
        verify(payments).findChargedOfTourist(TOURIST_ID);
        verify(refunds).findAllOfTourist(TOURIST_ID);
    }

    @Nested
    class Bookings {

        /** AC1: the trips the tourist will take, soonest first. */
        @Test
        void confirmedBookingsAreActiveSoonestFirst() {
            Booking later = booking(BookingState.CONFIRMED, Duration.ofDays(5));
            Booking sooner = booking(BookingState.CONFIRMED, Duration.ofDays(1));
            shown(paidAlone(later), paidAlone(sooner));

            TouristDashboardResponse dashboard = service.dashboard();

            assertThat(dashboard.bookings().active()).extracting(DashboardBooking::id)
                    .containsExactly(sooner.getId(), later.getId());
            assertThat(dashboard.bookings().past()).isEmpty();
        }

        /** AC1: the trips the tourist took, most recent first. */
        @Test
        void completedBookingsArePastMostRecentFirst() {
            Booking older = booking(BookingState.COMPLETED, Duration.ofDays(-10));
            Booking recent = booking(BookingState.COMPLETED, Duration.ofDays(-1));
            shown(paidAlone(older), paidAlone(recent));

            TouristDashboardResponse dashboard = service.dashboard();

            assertThat(dashboard.bookings().past()).extracting(DashboardBooking::id)
                    .containsExactly(recent.getId(), older.getId());
            assertThat(dashboard.bookings().active()).isEmpty();
        }

        /** AC1: the repository lists only paid trips to take or taken; any other is still left out. */
        @ParameterizedTest
        @EnumSource(value = BookingState.class, names = {"PENDING_PAYMENT", "EXPIRED", "CANCELLED"})
        void bookingsTheTouristWillNotTakeAreLeftOut(BookingState state) {
            shown(paidAlone(booking(state, Duration.ofDays(1))));

            TouristDashboardResponse dashboard = service.dashboard();

            assertThat(dashboard.bookings().active()).isEmpty();
            assertThat(dashboard.bookings().past()).isEmpty();
        }

        @Test
        void aBookingShowsItsTripAndCode() {
            Booking booking = booking(BookingState.CONFIRMED, Duration.ofDays(1));
            shown(paidAlone(booking));

            DashboardBooking listed = service.dashboard().bookings().active().getFirst();

            assertThat(listed.seats()).isEqualTo(1);
            assertThat(listed.price()).isEqualByComparingTo("20.00");
            assertThat(listed.status()).isEqualTo(BookingState.CONFIRMED);
            assertThat(listed.code()).isEqualTo(booking.getCode());
            assertThat(listed.itineraryId()).isNull();
            assertThat(listed.trip().id()).isEqualTo(booking.getTrip().getId());
            assertThat(listed.trip().title()).isEqualTo("Ria at dawn");
            assertThat(listed.trip().companyName()).isEqualTo("Ria Tours");
            assertThat(listed.trip().startTime()).isEqualTo(booking.getTrip().getScheduledStart());
        }

        /** AC2: amount, method and status of the payment that paid it; the amount is this booking's share (BR25). */
        @Test
        void aBookingShowsItsShareOfThePaymentThatPaidIt() {
            Itinerary itinerary = itinerary();
            Booking first = inItinerary(booking(BookingState.CONFIRMED, Duration.ofDays(2)), itinerary);
            Booking second = inItinerary(booking(BookingState.CONFIRMED, Duration.ofDays(2).plusHours(2)), itinerary);
            Payment payment = payment(PaymentStatus.SUCCEEDED, first, second);
            shown(allocation(payment, first), allocation(payment, second));

            List<DashboardBooking> active = service.dashboard().bookings().active();

            assertThat(active).extracting(DashboardBooking::payment).containsExactly(
                    new BookingPayment(payment.getId(), new BigDecimal("20.00"), PaymentMethodType.CARD,
                            PaymentStatus.SUCCEEDED),
                    new BookingPayment(payment.getId(), new BigDecimal("20.00"), PaymentMethodType.CARD,
                            PaymentStatus.SUCCEEDED));
            assertThat(active).extracting(DashboardBooking::itineraryId).containsOnly(itinerary.getId());
        }

        /** AC4: what the confirmation dialog shows before the tourist cancels (BR16). */
        @Test
        void anActiveBookingShowsWhatCancellingItNowGivesBack() {
            Booking inThirtyHours = booking(BookingState.CONFIRMED, Duration.ofHours(30));
            Booking inFiveHours = booking(BookingState.CONFIRMED, Duration.ofHours(5));
            Booking inOneHour = booking(BookingState.CONFIRMED, Duration.ofHours(1));
            shown(paidAlone(inThirtyHours), paidAlone(inFiveHours), paidAlone(inOneHour));

            List<DashboardBooking> active = service.dashboard().bookings().active();

            assertThat(active).extracting(DashboardBooking::id, DashboardBooking::cancellable,
                    DashboardBooking::refundPercentNow).containsExactly(
                            tuple(inOneHour.getId(), true, 0),
                            tuple(inFiveHours.getId(), true, 50),
                            tuple(inThirtyHours.getId(), true, 100));
        }

        /** AC4: a trip under way is still active (the operator has not ended it) but cannot be cancelled. */
        @Test
        void aTripUnderWayCannotBeCancelled() {
            shown(paidAlone(booking(BookingState.CONFIRMED, Duration.ofMinutes(-10))));

            DashboardBooking listed = service.dashboard().bookings().active().getFirst();

            assertThat(listed.cancellable()).isFalse();
            assertThat(listed.refundPercentNow()).isNull();
        }

        /** The trip's real state and times: a late trip has not started though its scheduled start passed. */
        @Test
        void aBookingShowsHowItsTripIsReallyGoing() {
            Booking late = booking(BookingState.CONFIRMED, Duration.ofMinutes(-10));
            late.getTrip().setStatus(tripStatus(TripState.SCHEDULED));
            Booking ended = booking(BookingState.COMPLETED, Duration.ofHours(-3));
            ended.getTrip().setStatus(tripStatus(TripState.COMPLETED));
            ended.getTrip().setActualStart(NOW.minus(Duration.ofHours(3)));
            ended.getTrip().setActualEnd(NOW.minus(Duration.ofHours(2)));
            shown(paidAlone(late), paidAlone(ended));

            TouristDashboardResponse.Bookings bookings = service.dashboard().bookings();

            assertThat(bookings.active().getFirst().progress())
                    .isEqualTo(new TripProgress(TripState.SCHEDULED, null, null, null));
            assertThat(bookings.past().getFirst().progress()).isEqualTo(new TripProgress(TripState.COMPLETED,
                    NOW.minus(Duration.ofHours(3)), NOW.minus(Duration.ofHours(2)), null));
        }

        /** SCRUM-429: while the trip is in progress, where its vehicle is, from its last telemetry reading. */
        @Test
        void aTripInProgressShowsWhereItsVehicleIs() {
            Booking booking = booking(BookingState.CONFIRMED, Duration.ofMinutes(-10));
            booking.getTrip().setStatus(tripStatus(TripState.IN_PROGRESS));
            booking.getTrip().setActualStart(NOW.minus(Duration.ofMinutes(8)));
            Vehicle vehicle = vehicle("RT-MOL-01", VehicleState.IN_USE);
            vehicle.setType(vehicleType(VehicleCategory.MOLICEIRO));
            vehicle.setLatitude(new BigDecimal("40.641100"));
            vehicle.setLongitude(new BigDecimal("-8.653600"));
            vehicle.setLastTelemetryAt(NOW.minusSeconds(5));
            booking.getTrip().setVehicle(vehicle);
            shown(paidAlone(booking));

            TripProgress progress = service.dashboard().bookings().active().getFirst().progress();

            assertThat(progress.state()).isEqualTo(TripState.IN_PROGRESS);
            assertThat(progress.actualStart()).isEqualTo(NOW.minus(Duration.ofMinutes(8)));
            assertThat(progress.vehicle()).isEqualTo(new VehiclePosition(new BigDecimal("40.641100"),
                    new BigDecimal("-8.653600"), NOW.minusSeconds(5)));
        }

        @Test
        void aPastBookingCannotBeCancelled() {
            shown(paidAlone(booking(BookingState.COMPLETED, Duration.ofDays(-1))));

            DashboardBooking listed = service.dashboard().bookings().past().getFirst();

            assertThat(listed.cancellable()).isFalse();
            assertThat(listed.refundPercentNow()).isNull();
        }
    }

    @Nested
    class Itineraries {

        /** AC4: once, however many of its trips are listed, and cancellable while none of its trips started. */
        @Test
        void anItineraryOfListedBookingsIsListedOnce() {
            Itinerary itinerary = itinerary();
            Booking first = inItinerary(booking(BookingState.CONFIRMED, Duration.ofDays(2)), itinerary);
            Booking second = inItinerary(booking(BookingState.CONFIRMED, Duration.ofDays(2).plusHours(2)), itinerary);
            Payment payment = payment(PaymentStatus.SUCCEEDED, first, second);
            shown(allocation(payment, first), allocation(payment, second));

            assertThat(service.dashboard().bookings().itineraries())
                    .containsExactly(new DashboardItinerary(itinerary.getId(), ItineraryState.BOOKED, true));
        }

        @Test
        void anItineraryUnderWayCannotBeCancelledWhole() {
            Itinerary itinerary = itinerary();
            Booking taken = inItinerary(booking(BookingState.COMPLETED, Duration.ofDays(-1)), itinerary);
            Booking ahead = inItinerary(booking(BookingState.CONFIRMED, Duration.ofDays(1)), itinerary);
            Payment payment = payment(PaymentStatus.SUCCEEDED, taken, ahead);
            shown(allocation(payment, taken), allocation(payment, ahead));

            assertThat(service.dashboard().bookings().itineraries())
                    .containsExactly(new DashboardItinerary(itinerary.getId(), ItineraryState.BOOKED, false));
        }

        @Test
        void singleTripsHaveNoItinerary() {
            shown(paidAlone(booking(BookingState.CONFIRMED, Duration.ofDays(1))));

            assertThat(service.dashboard().bookings().itineraries()).isEmpty();
        }
    }

    @Nested
    class Charges {

        /**
         * AC2 and AC4: a cancelled booking leaves the bookings part, but its payment and refund stay in the history
         * and in the total spent.
         */
        @Test
        void includeThePaymentsAndRefundsOfCancelledBookings() {
            Booking kept = booking(BookingState.CONFIRMED, Duration.ofDays(3));
            Booking cancelled = booking(BookingState.CANCELLED, Duration.ofDays(1));
            Payment paidKept = payment(PaymentStatus.SUCCEEDED, kept);
            paidKept.setCreatedAt(NOW.minus(Duration.ofDays(3)));
            Payment paidCancelled = payment(PaymentStatus.SUCCEEDED, cancelled);
            paidCancelled.setCreatedAt(NOW.minus(Duration.ofDays(2)));
            Refund refund = refund(paidCancelled, cancelled, "10.00", 50);
            shown(allocation(paidKept, kept));
            when(payments.findChargedOfTourist(TOURIST_ID)).thenReturn(List.of(paidKept, paidCancelled));
            when(refunds.findAllOfTourist(TOURIST_ID)).thenReturn(List.of(refund));

            TouristDashboardResponse dashboard = service.dashboard();

            assertThat(dashboard.bookings().active()).extracting(DashboardBooking::id).containsExactly(kept.getId());
            assertThat(dashboard.charges().entries()).extracting(ChargeEntry::type, ChargeEntry::id)
                    .containsExactly(
                            tuple(ChargeType.REFUND, refund.getId()),
                            tuple(ChargeType.PAYMENT, paidCancelled.getId()),
                            tuple(ChargeType.PAYMENT, paidKept.getId()));
            assertThat(dashboard.charges().totalPaid()).isEqualByComparingTo("40.00");
            assertThat(dashboard.charges().totalRefunded()).isEqualByComparingTo("10.00");
            assertThat(dashboard.charges().totalSpent()).isEqualByComparingTo("30.00");
        }
    }

    // ----- Helpers -----

    /** The allocations the repository finds for the tourist. */
    private void shown(PaymentAlloc... found) {
        when(allocations.findShownOfTourist(TOURIST_ID)).thenReturn(List.of(found));
    }

    /** One seat at 20.00 on a trip of "Ria Tours" leaving {@code departsIn} from now (negative: it left). */
    private static Booking booking(BookingState state, Duration departsIn) {
        Company company = new Company();
        company.setName("Ria Tours");
        Trip trip = withId(new Trip());
        trip.setTitle("Ria at dawn");
        trip.setCompany(company);
        trip.setPrice(new BigDecimal("20.00"));
        trip.setScheduledStart(NOW.plus(departsIn));
        trip.setScheduledEnd(NOW.plus(departsIn).plus(Duration.ofHours(1)));
        Booking booking = withId(new Booking());
        booking.setTrip(trip);
        booking.setSeats(1);
        booking.setPrice(trip.getPrice());
        booking.setStatus(bookingStatus(state));
        booking.setCode("BK-" + booking.getId().toString().substring(0, 6));
        booking.setCreatedAt(NOW.minus(Duration.ofDays(20)));
        return booking;
    }

    private static Itinerary itinerary() {
        Itinerary itinerary = withId(new Itinerary());
        itinerary.setStatus(ItineraryState.BOOKED);
        return itinerary;
    }

    private static Booking inItinerary(Booking booking, Itinerary itinerary) {
        booking.setItinerary(itinerary);
        return booking;
    }

    /** A card payment of these bookings, for their total, made a day ago. */
    private static Payment payment(PaymentStatus status, Booking... paid) {
        PaymentMethod card = new PaymentMethod();
        card.setMethod(PaymentMethodType.CARD);
        Payment payment = withId(new Payment());
        payment.setMethod(card);
        payment.setStatus(status);
        payment.setCreatedAt(NOW.minus(Duration.ofDays(1)));
        payment.getBookings().addAll(List.of(paid));
        payment.setAmount(List.of(paid).stream().map(Booking::getPrice).reduce(BigDecimal.ZERO, BigDecimal::add));
        return payment;
    }

    /** The booking's share of the payment (PaymentSplit: its price). */
    private static PaymentAlloc allocation(Payment payment, Booking booking) {
        PaymentAlloc allocation = withId(new PaymentAlloc());
        allocation.setPayment(payment);
        allocation.setBooking(booking);
        allocation.setAmount(booking.getPrice());
        return allocation;
    }

    /** The booking, paid on its own. */
    private static PaymentAlloc paidAlone(Booking booking) {
        return allocation(payment(PaymentStatus.SUCCEEDED, booking), booking);
    }

    private static Refund refund(Payment payment, Booking booking, String amount, int percent) {
        Refund refund = withId(new Refund());
        refund.setPayment(payment);
        refund.setBooking(booking);
        refund.setAmount(new BigDecimal(amount));
        refund.setPercent(percent);
        refund.setStatus(RefundStatus.SUCCEEDED);
        refund.setCreatedAt(NOW.minus(Duration.ofHours(1)));
        return refund;
    }
}
