package ua.tqs.joyride.unit.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.tourist.BookingDetailsResponse;
import ua.tqs.joyride.dto.tourist.BookingRequest;
import ua.tqs.joyride.dto.tourist.BookingResponse;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleType;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.tourist.BookingService;
import ua.tqs.joyride.service.operator.RulesOfUse;

/**
 * Business rules of booking seats (SCRUM-59): BR11 (never more seats than the trip has left), BR12 (no booking less
 * than 30 minutes before departure), BR15 (15 minutes to pay, then the booking expires), BR33 (seat limit per person
 * by vehicle type) and one unpaid booking per tourist and trip, to which they can add seats instead.
 */
@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final UUID TOURIST_ID = UUID.randomUUID();
    private static final BigDecimal PRICE = new BigDecimal("15.00");

    @Mock
    private TripRepository trips;

    @Mock
    private BookingRepository bookings;

    @Mock
    private BookingStatusRepository statuses;

    @Mock
    private TouristRepository tourists;

    @Mock
    private CurrentUserProvider currentUser;

    private Clock clock = Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE);
    private BookingService service;

    @BeforeEach
    void setUp() {
        lenient().when(currentUser.currentUser()).thenReturn(new CurrentUser(TOURIST_ID, null, Set.of(Role.TOURIST)));
        lenient().when(statuses.findByStatus(any())).thenAnswer(call -> Optional.of(status(call.getArgument(0))));
        lenient().when(tourists.getReferenceById(TOURIST_ID)).thenReturn(new Tourist());
        lenient().when(bookings.save(any(Booking.class))).thenAnswer(call -> withId(call.getArgument(0)));
        service = newService();
    }

    @Nested
    class BookSeats {

        /** AC1. */
        @Test
        void createsAnUnpaidBookingPricedPerSeatWithFifteenMinutesToPay() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));

            BookingResponse booking = service.book(new BookingRequest(trip.getId(), 2));

            assertThat(booking.status()).isEqualTo(BookingState.PENDING_PAYMENT);
            assertThat(booking.seats()).isEqualTo(2);
            assertThat(booking.price()).isEqualByComparingTo("30.00");
            assertThat(booking.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        }

        /** The booking code is only created when the payment confirms the booking. */
        @Test
        void savesTheBookingForTheTouristWithoutACodeYet() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));

            service.book(new BookingRequest(trip.getId(), 2));

            verify(bookings).save(argThat(saved ->
                    saved.getCode() == null && saved.getTourist() != null && saved.getTrip() == trip
                            && NOW.equals(saved.getCreatedAt())));
        }

        /** SCRUM-54 AC9: a trip without a vehicle or a driver is not offered to tourists, not even by its id. */
        @Test
        void tripWithoutADriverIsNotFound() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));
            trip.setDriver(null);

            assertThatThrownBy(() -> service.book(new BookingRequest(trip.getId(), 2)))
                    .isInstanceOf(ResourceNotFoundException.class);
            verify(bookings, never()).save(any());
        }

        /** SCRUM-54 AC9. */
        @Test
        void tripWithoutAVehicleIsNotFound() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));
            trip.setVehicle(null);

            assertThatThrownBy(() -> service.book(new BookingRequest(trip.getId(), 2)))
                    .isInstanceOf(ResourceNotFoundException.class);
            verify(bookings, never()).save(any());
        }

        @Test
        void unknownTripIsNotFound() {
            UUID unknown = UUID.randomUUID();
            when(trips.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.book(new BookingRequest(unknown, 2)))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @ParameterizedTest
        @EnumSource(value = TripState.class, names = "SCHEDULED", mode = EnumSource.Mode.EXCLUDE)
        void tripThatIsNoLongerScheduledCannotBeBooked(TripState state) {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));
            trip.getStatus().setStatus(state);

            assertRefused(() -> service.book(new BookingRequest(trip.getId(), 2)));
        }

        @Test
        void tripThatAlreadyStartedCannotBeBooked() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));
            trip.setActualStart(NOW);

            assertRefused(() -> service.book(new BookingRequest(trip.getId(), 2)));
        }

        /** BR12, AC3: at exactly 30 minutes before departure the booking is still accepted. */
        @ParameterizedTest
        @CsvSource({"PT29M59S, false", "PT30M, true"})
        void bookingCutoffIsThirtyMinutesBeforeDeparture(Duration timeToDeparture, boolean accepted) {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(timeToDeparture));

            if (accepted) {
                assertThat(service.book(new BookingRequest(trip.getId(), 2)).status())
                        .isEqualTo(BookingState.PENDING_PAYMENT);
            } else {
                assertRefused(() -> service.book(new BookingRequest(trip.getId(), 2)));
            }
        }

        /** BR11, AC2: every seat left can be booked, one more cannot. */
        @Test
        void canBookEverySeatLeft() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));
            seatsHeld(trip, 6);

            assertThat(service.book(new BookingRequest(trip.getId(), 4)).seats()).isEqualTo(4);
        }

        @Test
        void cannotBookMoreSeatsThanAreLeft() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));
            seatsHeld(trip, 6);

            assertRefused(() -> service.book(new BookingRequest(trip.getId(), 5)), "Only 4 seats left");
        }

        /** BR11, AC4: the tourist who loses the race for the last seat is told there are none left. */
        @Test
        void fullTripIsRefusedWithNoSeatsLeft() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));
            seatsHeld(trip, 10);

            assertRefused(() -> service.book(new BookingRequest(trip.getId(), 1)), "No seats left");
        }

        /** The seat count is read with the trip locked, so two bookings of the last seat cannot both succeed. */
        @Test
        void countsTheSeatsWithTheTripLocked() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));

            service.book(new BookingRequest(trip.getId(), 2));

            verify(trips).findByIdForUpdate(trip.getId());
            verify(trips, never()).findById(any());
        }

        /** BR15: unpaid bookings older than 15 minutes no longer hold seats. */
        @Test
        void unpaidBookingsHoldSeatsForFifteenMinutes() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));

            service.book(new BookingRequest(trip.getId(), 2));

            verify(bookings).seatsHeldOnTrip(trip.getId(), NOW);
        }

        /** BR33, AC6: the limit counts every seat the tourist already holds on the trip. */
        @ParameterizedTest
        @CsvSource({"0, 4, true", "0, 5, false", "2, 2, true", "2, 3, false"})
        void touristCannotHoldMoreSeatsThanTheVehicleTypeAllows(int alreadyHeld, int seats, boolean accepted) {
            Trip trip = trip(VehicleCategory.TUKTUK, 12, NOW.plus(Duration.ofHours(2)));
            when(bookings.seatsHeldOnTripByTourist(eq(trip.getId()), eq(TOURIST_ID), any())).thenReturn(alreadyHeld);

            if (accepted) {
                assertThat(service.book(new BookingRequest(trip.getId(), seats)).seats()).isEqualTo(seats);
            } else {
                assertRefused(() -> service.book(new BookingRequest(trip.getId(), seats)), "4 seats");
            }
        }

        /** AC7: a second unpaid booking on the same trip is refused; the tourist adds seats to the first one. */
        @Test
        void touristWithAnUnpaidBookingOnTheTripCannotBookAgain() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));
            when(bookings.existsUnpaid(eq(trip.getId()), eq(TOURIST_ID), any())).thenReturn(true);

            assertRefused(() -> service.book(new BookingRequest(trip.getId(), 1)), "add seats");
            verify(bookings, never()).save(any());
        }
    }

    @Nested
    class AddSeats {

        private Trip trip;
        private Booking booking;

        @BeforeEach
        void myUnpaidBookingOfTwoSeats() {
            trip = trip(VehicleCategory.TUKTUK, 10, NOW.plus(Duration.ofHours(2)));
            booking = myBooking(trip, 2, BookingState.PENDING_PAYMENT, NOW);
            clock = Clock.fixed(NOW.plus(Duration.ofMinutes(5)), ClockConfig.PLATFORM_ZONE);
            service = newService();
        }

        /** AC7: the price follows the new number of seats, but the time to pay does not restart (BR15). */
        @Test
        void recalculatesThePriceAndKeepsTheTimeToPay() {
            when(bookings.seatsHeldOnTripByTourist(eq(trip.getId()), eq(TOURIST_ID), any())).thenReturn(2);

            BookingResponse changed = service.addSeats(booking.getId(), 3);

            assertThat(changed.seats()).isEqualTo(3);
            assertThat(changed.price()).isEqualByComparingTo("45.00");
            assertThat(changed.status()).isEqualTo(BookingState.PENDING_PAYMENT);
            assertThat(changed.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        }

        /** BR33: the seats the tourist already holds count, including this booking's. */
        @Test
        void addedSeatsMustStayWithinTheLimitPerPerson() {
            when(bookings.seatsHeldOnTripByTourist(eq(trip.getId()), eq(TOURIST_ID), any())).thenReturn(2);

            assertRefused(() -> service.addSeats(booking.getId(), 5), "4 seats");
            assertThat(booking.getSeats()).isEqualTo(2);
        }

        /** BR11: only the added seats need to be free. */
        @Test
        void addedSeatsMustBeLeftOnTheTrip() {
            when(bookings.seatsHeldOnTrip(eq(trip.getId()), any())).thenReturn(9);

            assertRefused(() -> service.addSeats(booking.getId(), 4), "Only 1 seat left");
            assertThat(booking.getSeats()).isEqualTo(2);
        }

        /** A paid booking cannot change: the tourist cancels it and books again. */
        @Test
        void paidBookingCannotGetMoreSeats() {
            booking.setStatus(status(BookingState.CONFIRMED));

            assertRefused(() -> service.addSeats(booking.getId(), 3), "cancel");
        }

        @Test
        void bookingWhoseTimeToPayIsOverCannotGetMoreSeats() {
            clock = Clock.fixed(NOW.plus(Duration.ofMinutes(15)).plusSeconds(1), ClockConfig.PLATFORM_ZONE);
            service = newService();

            assertRefused(() -> service.addSeats(booking.getId(), 3));
        }

        @ParameterizedTest
        @CsvSource({"2", "1"})
        void seatsCanOnlyBeAdded(int seats) {
            assertRefused(() -> service.addSeats(booking.getId(), seats));
        }

        @Test
        void bookingOfAnotherTouristIsNotFound() {
            UUID someoneElses = UUID.randomUUID();
            when(bookings.findByIdAndTouristUserId(someoneElses, TOURIST_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.addSeats(someoneElses, 3)).isInstanceOf(ResourceNotFoundException.class);
        }
    }

    /** My bookings (SCRUM-62), e.g. the cart: the unpaid ones still within their 15 minutes to pay. */
    @Nested
    class ListMyBookings {

        @Test
        void listsEachBookingWithItsTripAndItinerary() {
            Trip trip = trip(VehicleCategory.TUKTUK, 10, NOW.plus(Duration.ofHours(2)));
            trip.setTitle("Old town tuktuk");
            trip.setScheduledEnd(NOW.plus(Duration.ofHours(3)));
            Company company = new Company();
            company.setName("Tuk Aveiro");
            trip.setCompany(company);
            Hub hub = new Hub();
            hub.setName("Aveiro Station");
            trip.setHub(hub);
            Itinerary itinerary = new Itinerary();
            ReflectionTestUtils.setField(itinerary, "id", UUID.randomUUID());
            Booking booking = myBooking(trip, 2, BookingState.PENDING_PAYMENT, NOW);
            booking.setItinerary(itinerary);
            when(bookings.findAllOfTourist(TOURIST_ID)).thenReturn(List.of(booking));

            List<BookingDetailsResponse> mine = service.listMine(null);

            assertThat(mine).singleElement().satisfies(details -> {
                assertThat(details.id()).isEqualTo(booking.getId());
                assertThat(details.seats()).isEqualTo(2);
                assertThat(details.price()).isEqualByComparingTo("30.00");
                assertThat(details.status()).isEqualTo(BookingState.PENDING_PAYMENT);
                assertThat(details.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
                assertThat(details.itineraryId()).isEqualTo(itinerary.getId());
                assertThat(details.trip().id()).isEqualTo(trip.getId());
                assertThat(details.trip().title()).isEqualTo("Old town tuktuk");
                assertThat(details.trip().companyName()).isEqualTo("Tuk Aveiro");
                assertThat(details.trip().vehicleType()).isEqualTo(VehicleCategory.TUKTUK);
                assertThat(details.trip().departurePoint()).isEqualTo("Aveiro Station");
                assertThat(details.trip().startTime()).isEqualTo(NOW.plus(Duration.ofHours(2)));
                assertThat(details.trip().endTime()).isEqualTo(NOW.plus(Duration.ofHours(3)));
                assertThat(details.trip().price()).isEqualByComparingTo(PRICE);
            });
        }

        /** The cart: only unpaid bookings still in time (BR15); one past its 15 minutes is EXPIRED, even unmarked. */
        @Test
        void filtersByTheStateTheTouristSees() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));
            Booking inTime = myBooking(trip, 1, BookingState.PENDING_PAYMENT, NOW.minus(Duration.ofMinutes(14)));
            Booking overdue = myBooking(trip, 1, BookingState.PENDING_PAYMENT, NOW.minus(Duration.ofMinutes(16)));
            Booking paid = myBooking(trip, 1, BookingState.CONFIRMED, NOW.minus(Duration.ofHours(1)));
            when(bookings.findAllOfTourist(TOURIST_ID)).thenReturn(List.of(inTime, overdue, paid));

            assertThat(service.listMine(BookingState.PENDING_PAYMENT)).extracting(BookingDetailsResponse::id)
                    .containsExactly(inTime.getId());
            assertThat(service.listMine(BookingState.EXPIRED)).extracting(BookingDetailsResponse::id)
                    .containsExactly(overdue.getId());
            assertThat(service.listMine(null)).extracting(BookingDetailsResponse::status)
                    .containsExactly(BookingState.PENDING_PAYMENT, BookingState.EXPIRED, BookingState.CONFIRMED);
            assertThat(overdue.getStatus().getStatus()).as("listing does not change the booking")
                    .isEqualTo(BookingState.PENDING_PAYMENT);
        }

        /** A trip whose company, hub or vehicle is missing is still listed, without those details. */
        @Test
        void listsABookingWhoseTripLacksDetails() {
            Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));
            trip.setVehicle(null);
            Booking booking = myBooking(trip, 1, BookingState.CONFIRMED, NOW);
            when(bookings.findAllOfTourist(TOURIST_ID)).thenReturn(List.of(booking));

            assertThat(service.listMine(null)).singleElement().satisfies(details -> {
                assertThat(details.trip().companyName()).isNull();
                assertThat(details.trip().vehicleType()).isNull();
                assertThat(details.trip().departurePoint()).isNull();
                assertThat(details.itineraryId()).isNull();
            });
        }

        @Test
        void noBookingsIsAnEmptyList() {
            when(bookings.findAllOfTourist(TOURIST_ID)).thenReturn(List.of());

            assertThat(service.listMine(BookingState.PENDING_PAYMENT)).isEmpty();
        }
    }

    /** BR15, AC5: the booking is unpaid up to 15:00 after it was made, and expired from then on. */
    @ParameterizedTest
    @CsvSource({"PT15M, PENDING_PAYMENT", "PT15M1S, EXPIRED"})
    void unpaidBookingExpiresFifteenMinutesAfterItWasMade(Duration sinceBooking, BookingState expected) {
        Trip trip = trip(VehicleCategory.MOLICEIRO, 10, NOW.plus(Duration.ofHours(2)));
        Booking booking = myBooking(trip, 2, BookingState.PENDING_PAYMENT, NOW);
        clock = Clock.fixed(NOW.plus(sinceBooking), ClockConfig.PLATFORM_ZONE);
        service = newService();

        assertThat(service.getBooking(booking.getId()).status()).isEqualTo(expected);
    }

    /** BR15: the scheduled job expires every unpaid booking made more than 15 minutes ago. */
    @Test
    void expiresUnpaidBookingsMadeMoreThanFifteenMinutesAgo() {
        service.expireUnpaidBookings();

        verify(bookings).expireUnpaidPastDeadline(NOW);
    }

    // ----- Helpers -----

    private BookingService newService() {
        return new BookingService(trips, bookings, statuses, tourists, currentUser, companyId -> RulesOfUse.defaults(), clock);
    }

    /** A scheduled trip, locked by the service when it is read, with no seat held yet unless a test says so. */
    private Trip trip(VehicleCategory vehicleType, int capacity, Instant start) {
        VehicleType type = new VehicleType();
        type.setType(vehicleType);
        Vehicle vehicle = new Vehicle();
        vehicle.setType(type);
        TripStatus scheduled = new TripStatus();
        scheduled.setStatus(TripState.SCHEDULED);

        Trip trip = new Trip();
        ReflectionTestUtils.setField(trip, "id", UUID.randomUUID());
        trip.setCompany(new Company());
        trip.setVehicle(vehicle);
        trip.setDriver(new Driver());
        trip.setStatus(scheduled);
        trip.setCapacity(capacity);
        trip.setPrice(PRICE);
        trip.setScheduledStart(start);
        lenient().when(trips.findByIdForUpdate(trip.getId())).thenReturn(Optional.of(trip));
        return trip;
    }

    private void seatsHeld(Trip trip, int seats) {
        when(bookings.seatsHeldOnTrip(eq(trip.getId()), any())).thenReturn(seats);
    }

    private Booking myBooking(Trip trip, int seats, BookingState state, Instant createdAt) {
        Booking booking = new Booking();
        ReflectionTestUtils.setField(booking, "id", UUID.randomUUID());
        booking.setTrip(trip);
        booking.setSeats(seats);
        booking.setPrice(PRICE.multiply(BigDecimal.valueOf(seats)));
        booking.setStatus(status(state));
        booking.setCreatedAt(createdAt);
        lenient().when(bookings.findByIdAndTouristUserId(booking.getId(), TOURIST_ID))
                .thenReturn(Optional.of(booking));
        return booking;
    }

    private static BookingStatus status(BookingState state) {
        BookingStatus status = new BookingStatus();
        status.setStatus(state);
        return status;
    }

    private static Booking withId(Booking booking) {
        if (booking.getId() == null) {
            ReflectionTestUtils.setField(booking, "id", UUID.randomUUID());
        }
        return booking;
    }

    private static void assertRefused(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(BusinessRuleException.class);
    }

    private static void assertRefused(ThrowingCallable call, String reason) {
        assertThatThrownBy(call).isInstanceOf(BusinessRuleException.class).hasMessageContaining(reason);
    }
}
