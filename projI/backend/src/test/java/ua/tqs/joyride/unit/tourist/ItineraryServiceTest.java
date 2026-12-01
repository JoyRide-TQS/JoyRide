package ua.tqs.joyride.unit.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.tourist.ItineraryResponse;
import ua.tqs.joyride.dto.tourist.ItineraryTripResponse;
import ua.tqs.joyride.dto.tourist.TripAvailability;
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleType;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.tourist.ItineraryRepository;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.tourist.BookingService;
import ua.tqs.joyride.service.tourist.ItineraryService;
import ua.tqs.joyride.service.operator.RulesOfUse;

/**
 * Building and booking an itinerary (SCRUM-60). The BR13 checks themselves are in {@link ItineraryRulesTest}; here,
 * that they are applied, plus: one draft per tourist, one group size for every trip (BR11, BR33), only bookable trips
 * (BR12), trips that change after they were added (AC10) and booking all or nothing (BR14). The booking rules of
 * SCRUM-59 run for real ({@link BookingService} on the same mocks).
 */
@ExtendWith(MockitoExtension.class)
class ItineraryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final Instant TOMORROW_NINE = Instant.parse("2026-12-02T09:00:00Z");
    private static final UUID TOURIST_ID = UUID.randomUUID();

    @Mock
    private ItineraryRepository itineraries;

    @Mock
    private TripRepository trips;

    @Mock
    private BookingRepository bookings;

    @Mock
    private BookingStatusRepository statuses;

    @Mock
    private TouristRepository tourists;

    @Mock
    private UserRepository users;

    @Mock
    private CurrentUserProvider currentUser;

    private final Clock clock = Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE);
    private ItineraryService service;

    @BeforeEach
    void setUp() {
        lenient().when(currentUser.currentUser()).thenReturn(new CurrentUser(TOURIST_ID, null, Set.of(Role.TOURIST)));
        lenient().when(statuses.findByStatus(any())).thenAnswer(call -> Optional.of(status(call.getArgument(0))));
        lenient().when(tourists.getReferenceById(TOURIST_ID)).thenReturn(new Tourist());
        lenient().when(users.getReferenceById(TOURIST_ID)).thenReturn(new User());
        lenient().when(itineraries.save(any(Itinerary.class))).thenAnswer(call -> withId(call.getArgument(0)));
        BookingService bookingService = new BookingService(trips, bookings, statuses, tourists, currentUser, companyId -> RulesOfUse.defaults(), clock);
        service = new ItineraryService(itineraries, trips, bookings, users, bookingService, currentUser, clock);
    }

    @Nested
    class Start {

        @Test
        void startsAnEmptyDraftForTheGroup() {
            ItineraryResponse itinerary = service.start(2);

            assertThat(itinerary.status()).isEqualTo(ItineraryState.DRAFT);
            assertThat(itinerary.seats()).isEqualTo(2);
            assertThat(itinerary.trips()).isEmpty();
            assertThat(itinerary.totalPrice()).isEqualByComparingTo("0");
            assertThat(itinerary.bookable()).isFalse();
        }

        /** AC11: a booked itinerary waiting for payment is not a draft, so it does not count. */
        @Test
        void refusesASecondDraft() {
            when(itineraries.existsByUserIdAndStatus(TOURIST_ID, ItineraryState.DRAFT)).thenReturn(true);

            assertRefused(() -> service.start(3));
            verify(itineraries, never()).save(any());
        }
    }

    @Nested
    class Read {

        @Test
        void noDraftIsNotFound() {
            assertThatThrownBy(() -> service.getDraft()).isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void anotherTouristsItineraryIsNotFound() {
            UUID theirs = UUID.randomUUID();

            assertThatThrownBy(() -> service.getItinerary(theirs)).isInstanceOf(ResourceNotFoundException.class);
            verify(itineraries).findByIdAndUserId(theirs, TOURIST_ID);
        }

        /** AC1: in chronological order, whatever the order they were added in, with the total for the group. */
        @Test
        void listsTheTripsChronologicallyWithTheTotalPrice() {
            Itinerary draft = draft(2);
            Trip train = trip("Beach train", "Costa Nova Go", TOMORROW_NINE.plus(Duration.ofHours(5)), "8.00");
            Trip canal = trip("Morning canal", "Ria Tours", TOMORROW_NINE, "15.00");
            Trip tuktuk = trip("Old town tuktuk", "Tuk Aveiro", TOMORROW_NINE.plus(Duration.ofHours(2)), "20.00");

            service.addTrip(train.getId());
            service.addTrip(canal.getId());
            ItineraryResponse itinerary = service.addTrip(tuktuk.getId());

            assertThat(itinerary.trips()).extracting(ItineraryTripResponse::title)
                    .containsExactly("Morning canal", "Old town tuktuk", "Beach train");
            assertThat(itinerary.trips()).extracting(ItineraryTripResponse::companyName)
                    .containsExactly("Ria Tours", "Tuk Aveiro", "Costa Nova Go");
            assertThat(itinerary.totalPrice()).isEqualByComparingTo("86.00");
            assertThat(itinerary.bookable()).isTrue();
            assertThat(draft.getTrips()).hasSize(3);
        }
    }

    @Nested
    class AddTrip {

        @Test
        void unknownTripIsNotFound() {
            draft(2);
            UUID unknown = UUID.randomUUID();

            assertThatThrownBy(() -> service.addTrip(unknown)).isInstanceOf(ResourceNotFoundException.class);
        }

        /** SCRUM-54 AC9: a trip without a vehicle or a driver is not offered to tourists, not even by its id. */
        @Test
        void tripWithoutADriverIsNotFound() {
            Itinerary draft = draft(2);
            Trip trip = trip("Morning canal", TOMORROW_NINE);
            trip.setDriver(null);

            assertThatThrownBy(() -> service.addTrip(trip.getId())).isInstanceOf(ResourceNotFoundException.class);
            assertThat(draft.getTrips()).isEmpty();
        }

        /** SCRUM-54 AC9. */
        @Test
        void tripWithoutAVehicleIsNotFound() {
            Itinerary draft = draft(2);
            Trip trip = trip("Morning canal", TOMORROW_NINE);
            trip.setVehicle(null);

            assertThatThrownBy(() -> service.addTrip(trip.getId())).isInstanceOf(ResourceNotFoundException.class);
            assertThat(draft.getTrips()).isEmpty();
        }

        @Test
        void refusesACancelledTrip() {
            Itinerary draft = draft(2);
            Trip trip = trip("Morning canal", TOMORROW_NINE);
            trip.getStatus().setStatus(TripState.CANCELLED);

            assertRefused(() -> service.addTrip(trip.getId()));
            assertThat(draft.getTrips()).isEmpty();
        }

        /** BR12: bookings close 30 minutes before departure. */
        @Test
        void refusesATripWhoseBookingsAreClosed() {
            Trip trip = trip("Soon", NOW.plus(Duration.ofMinutes(29)));
            draft(2);

            assertRefused(() -> service.addTrip(trip.getId()), "30 minutes");
        }

        /** AC7, BR11: the tourist is asked to change the number of seats. */
        @Test
        void refusesATripWithFewerSeatsLeftThanTheGroup() {
            Trip small = trip("Small canal", TOMORROW_NINE);
            seatsHeld(small, small.getCapacity() - 3);
            Itinerary draft = draft(4);

            assertRefused(() -> service.addTrip(small.getId()), "Only 3 seats left");
            assertRefused(() -> service.addTrip(small.getId()), "number of seats");
            assertThat(draft.getTrips()).isEmpty();
        }

        /** AC7, BR33: a tuktuk takes at most 4 seats per person. */
        @Test
        void refusesAGroupBiggerThanTheVehicleAllowsPerPerson() {
            Trip tuktuk = trip("Old town tuktuk", TOMORROW_NINE);
            tuktuk.getVehicle().getType().setType(VehicleCategory.TUKTUK);
            draft(5);

            assertRefused(() -> service.addTrip(tuktuk.getId()), "at most 4 seats");
        }

        /** BR13 (see ItineraryRulesTest): the trip is checked against the trips already in the itinerary. */
        @Test
        void appliesTheItineraryRules() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            Trip overlapping = trip("Overlapping", canal.getScheduledEnd().minusSeconds(1));
            Itinerary draft = draft(2, canal);

            assertRefused(() -> service.addTrip(overlapping.getId()), "overlaps");
            assertThat(draft.getTrips()).containsExactly(canal);
        }
    }

    /** AC9. */
    @Nested
    class ChangeTheDraft {

        @Test
        void changesTheGroupSizeAndTheTotalPrice() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            Itinerary draft = draft(2, canal);

            ItineraryResponse itinerary = service.changeSeats(3);

            assertThat(itinerary.seats()).isEqualTo(3);
            assertThat(itinerary.totalPrice()).isEqualByComparingTo("45.00");
            assertThat(draft.getSeats()).isEqualTo(3);
        }

        /** AC7: the new group size must fit every trip. */
        @Test
        void refusesAGroupThatNoLongerFitsATrip() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            Trip small = trip("Small canal", TOMORROW_NINE.plus(Duration.ofHours(3)));
            seatsHeld(small, small.getCapacity() - 3);
            Itinerary draft = draft(2, canal, small);

            assertRefused(() -> service.changeSeats(4), "Small canal");
            assertThat(draft.getSeats()).isEqualTo(2);
        }

        @Test
        void removesATrip() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            Trip tuktuk = trip("Old town tuktuk", TOMORROW_NINE.plus(Duration.ofHours(2)));
            Itinerary draft = draft(2, canal, tuktuk);

            ItineraryResponse itinerary = service.removeTrip(canal.getId());

            assertThat(itinerary.trips()).extracting(ItineraryTripResponse::title).containsExactly("Old town tuktuk");
            assertThat(draft.getTrips()).containsExactly(tuktuk);
        }

        @Test
        void aTripThatIsNotInTheDraftIsNotFound() {
            draft(2, trip("Morning canal", TOMORROW_NINE));
            UUID other = UUID.randomUUID();

            assertThatThrownBy(() -> service.removeTrip(other)).isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> service.substituteTrip(other, other))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void discardsTheDraft() {
            Itinerary draft = draft(2, trip("Morning canal", TOMORROW_NINE));

            service.discard();

            verify(itineraries).delete(draft);
        }

        /** AC10: the substitute only has to fit the other trips, so it may overlap the trip it replaces. */
        @Test
        void substitutesATripInOneStep() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            Trip tuktuk = trip("Old town tuktuk", TOMORROW_NINE.plus(Duration.ofHours(2)));
            Trip lateCanal = trip("Late canal", TOMORROW_NINE.plus(Duration.ofMinutes(30)));
            canal.getStatus().setStatus(TripState.CANCELLED);
            Itinerary draft = draft(2, canal, tuktuk);

            ItineraryResponse itinerary = service.substituteTrip(canal.getId(), lateCanal.getId());

            assertThat(itinerary.trips()).extracting(ItineraryTripResponse::title)
                    .containsExactly("Late canal", "Old town tuktuk");
            assertThat(itinerary.bookable()).isTrue();
            assertThat(draft.getTrips()).containsExactlyInAnyOrder(lateCanal, tuktuk);
        }

        @Test
        void aRefusedSubstituteKeepsTheOriginalTrip() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            Trip tuktuk = trip("Old town tuktuk", TOMORROW_NINE.plus(Duration.ofHours(2)));
            Trip overlapsTheTuktuk = trip("Overlapping", tuktuk.getScheduledStart().plus(Duration.ofMinutes(10)));
            Itinerary draft = draft(2, canal, tuktuk);

            assertRefused(() -> service.substituteTrip(canal.getId(), overlapsTheTuktuk.getId()), "overlaps");
            assertThat(draft.getTrips()).containsExactly(canal, tuktuk);
        }
    }

    /** AC10: a trip that changed after it was added is shown as such, and the itinerary cannot be booked. */
    @Nested
    class TripNoLongerAvailable {

        @Test
        void aCancelledTripIsShownAsCancelled() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            draft(2, canal);
            canal.getStatus().setStatus(TripState.CANCELLED);

            assertAvailability(TripAvailability.CANCELLED);
        }

        /** SCRUM-54 AC9: a trip that lost its driver after it was added is no longer offered. */
        @Test
        void aTripThatLostItsDriverIsShownAsNotOffered() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            draft(2, canal);
            canal.setDriver(null);

            assertAvailability(TripAvailability.NOT_OFFERED);
        }

        /** SCRUM-54 AC9: without its vehicle, the trip has no vehicle type either. */
        @Test
        void aTripThatLostItsVehicleIsShownAsNotOffered() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            draft(2, canal);
            canal.setVehicle(null);

            assertAvailability(TripAvailability.NOT_OFFERED);
            assertThat(service.getDraft().trips()).singleElement()
                    .extracting(ItineraryTripResponse::vehicleType).isNull();
        }

        @Test
        void bookingIsRefusedWhenATripIsNoLongerOffered() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            Trip tuktuk = trip("Old town tuktuk", TOMORROW_NINE.plus(Duration.ofHours(2)));
            Itinerary draft = draft(2, canal, tuktuk);
            tuktuk.setVehicle(null);

            assertRefused(() -> service.book(), "Old town tuktuk");
            verify(bookings, never()).save(any());
            assertThat(draft.getStatus()).isEqualTo(ItineraryState.DRAFT);
        }

        @Test
        void aTripThatStartedOrClosedIsShownAsClosed() {
            Trip soon = trip("Morning canal", NOW.plus(Duration.ofMinutes(29)));
            draft(2, soon);

            assertAvailability(TripAvailability.CLOSED);
        }

        @Test
        void aTripWithFewerSeatsLeftThanTheGroupIsShownAsFull() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            seatsHeld(canal, canal.getCapacity() - 1);
            draft(2, canal);

            assertAvailability(TripAvailability.FULL);
        }

        @Test
        void anAvailableTripHasNoReason() {
            draft(2, trip("Morning canal", TOMORROW_NINE));

            assertThat(service.getDraft().trips()).singleElement().satisfies(trip -> {
                assertThat(trip.availability()).isEqualTo(TripAvailability.AVAILABLE);
                assertThat(trip.unavailableReason()).isNull();
            });
        }

        /** BR12 is checked again when booking: the trip was bookable when added, but is closed by now. */
        @Test
        void bookingIsRefusedWhenATripClosedSinceItWasAdded() {
            Trip soon = trip("Morning canal", NOW.plus(Duration.ofMinutes(29)));
            Itinerary draft = draft(2, soon);

            assertRefused(() -> service.book(), "30 minutes");
            verify(bookings, never()).save(any());
            assertThat(draft.getStatus()).isEqualTo(ItineraryState.DRAFT);
        }

        @Test
        void bookingIsRefusedUntilTheTripIsSubstitutedOrRemoved() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            Itinerary draft = draft(2, canal);
            canal.getStatus().setStatus(TripState.CANCELLED);

            assertRefused(() -> service.book(), "Morning canal");
            assertThat(draft.getStatus()).isEqualTo(ItineraryState.DRAFT);
        }

        private void assertAvailability(TripAvailability availability) {
            ItineraryResponse itinerary = service.getDraft();

            assertThat(itinerary.trips()).singleElement().satisfies(trip -> {
                assertThat(trip.availability()).isEqualTo(availability);
                assertThat(trip.unavailableReason()).isEqualTo(availability.reason()).isNotBlank();
            });
            assertThat(itinerary.bookable()).isFalse();
        }
    }

    @Nested
    class Book {

        /** AC6: one unpaid booking per trip for the group, with 15 minutes to pay (BR15), all made with the itinerary. */
        @Test
        void booksEachTripForTheGroup() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            Trip tuktuk = trip("Old town tuktuk", TOMORROW_NINE.plus(Duration.ofHours(2)));
            Itinerary draft = draft(2, canal, tuktuk);

            ItineraryResponse itinerary = service.book();

            ArgumentCaptor<Booking> saved = ArgumentCaptor.forClass(Booking.class);
            verify(bookings, times(2)).save(saved.capture());
            assertThat(saved.getAllValues()).allSatisfy(booking -> {
                assertThat(booking.getSeats()).isEqualTo(2);
                assertThat(booking.getStatus().getStatus()).isEqualTo(BookingState.PENDING_PAYMENT);
                assertThat(booking.getCreatedAt()).isEqualTo(NOW);
                assertThat(booking.getItinerary()).isSameAs(draft);
                assertThat(booking.getTourist()).isNotNull();
            });
            assertThat(saved.getAllValues()).extracting(Booking::getTrip).containsExactlyInAnyOrder(canal, tuktuk);
            assertThat(saved.getAllValues()).extracting(Booking::getPrice)
                    .usingElementComparator(BigDecimal::compareTo)
                    .containsExactlyInAnyOrder(new BigDecimal("30.00"), new BigDecimal("30.00"));
            assertThat(itinerary.status()).isEqualTo(ItineraryState.BOOKED);
            assertThat(draft.getStatus()).isEqualTo(ItineraryState.BOOKED);
        }

        /** AC5, BR14: seats are checked again when booking; one trip that cannot be booked stops the whole itinerary. */
        @Test
        void booksNothingWhenOneTripCannotBeBooked() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            Trip train = trip("Beach train", TOMORROW_NINE.plus(Duration.ofHours(5)));
            Itinerary draft = draft(2, canal, train);
            seatsHeld(train, train.getCapacity() - 1);

            assertRefused(() -> service.book(), "Beach train");
            verify(bookings, never()).save(any());
            assertThat(draft.getStatus()).isEqualTo(ItineraryState.DRAFT);
        }

        /** The one-unpaid-booking-per-trip rule of SCRUM-59 still applies. */
        @Test
        void booksNothingWhenTheTouristAlreadyHasAnUnpaidBookingOnATrip() {
            Trip canal = trip("Morning canal", TOMORROW_NINE);
            draft(2, canal);
            when(bookings.existsUnpaid(eq(canal.getId()), eq(TOURIST_ID), any())).thenReturn(true);

            assertRefused(() -> service.book(), "unpaid booking");
            verify(bookings, never()).save(any());
        }

        /** Two itineraries with the same trips lock them in the same order, so they cannot deadlock. */
        @Test
        void locksTheTripsInIdOrder() {
            List<Trip> threeTrips = new ArrayList<>(List.of(
                    trip("Morning canal", TOMORROW_NINE),
                    trip("Old town tuktuk", TOMORROW_NINE.plus(Duration.ofHours(2))),
                    trip("Beach train", TOMORROW_NINE.plus(Duration.ofHours(5)))));
            draft(2, threeTrips.toArray(Trip[]::new));

            service.book();

            threeTrips.sort(Comparator.comparing(Trip::getId));
            InOrder locks = inOrder(trips);
            threeTrips.forEach(trip -> locks.verify(trips).findByIdForUpdate(trip.getId()));
        }

        @Test
        void refusesAnEmptyItinerary() {
            draft(2);

            assertRefused(() -> service.book(), "at least one trip");
        }
    }

    // ----- Helpers -----

    /** The tourist's draft for this group, with these trips. */
    private Itinerary draft(int seats, Trip... tripsInIt) {
        Itinerary draft = new Itinerary();
        ReflectionTestUtils.setField(draft, "id", UUID.randomUUID());
        draft.setStatus(ItineraryState.DRAFT);
        draft.setSeats(seats);
        draft.getTrips().addAll(List.of(tripsInIt));
        lenient().when(itineraries.findByUserIdAndStatus(TOURIST_ID, ItineraryState.DRAFT))
                .thenReturn(Optional.of(draft));
        return draft;
    }

    private Trip trip(String title, Instant start) {
        return trip(title, "Ria Tours", start, "15.00");
    }

    /** A scheduled one-hour moliceiro trip with 10 seats, none held unless a test says so. */
    private Trip trip(String title, String companyName, Instant start, String price) {
        Company company = new Company();
        company.setName(companyName);
        Hub hub = new Hub();
        hub.setName("Hub of " + companyName);
        VehicleType type = new VehicleType();
        type.setType(VehicleCategory.MOLICEIRO);
        Vehicle vehicle = new Vehicle();
        vehicle.setType(type);
        TripStatus scheduled = new TripStatus();
        scheduled.setStatus(TripState.SCHEDULED);

        Trip trip = new Trip();
        ReflectionTestUtils.setField(trip, "id", UUID.randomUUID());
        trip.setTitle(title);
        trip.setCompany(company);
        trip.setHub(hub);
        trip.setVehicle(vehicle);
        trip.setDriver(new Driver());
        trip.setStatus(scheduled);
        trip.setCapacity(10);
        trip.setPrice(new BigDecimal(price));
        trip.setScheduledStart(start);
        trip.setScheduledEnd(start.plus(Duration.ofHours(1)));
        lenient().when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));
        lenient().when(trips.findByIdForUpdate(trip.getId())).thenReturn(Optional.of(trip));
        return trip;
    }

    private void seatsHeld(Trip trip, int seats) {
        lenient().when(bookings.seatsHeldOnTrip(eq(trip.getId()), any())).thenReturn(seats);
    }

    private static BookingStatus status(BookingState state) {
        BookingStatus status = new BookingStatus();
        status.setStatus(state);
        return status;
    }

    private static Itinerary withId(Itinerary itinerary) {
        if (itinerary.getId() == null) {
            ReflectionTestUtils.setField(itinerary, "id", UUID.randomUUID());
        }
        return itinerary;
    }

    private static void assertRefused(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(BusinessRuleException.class);
    }

    private static void assertRefused(ThrowingCallable call, String reason) {
        assertThatThrownBy(call).isInstanceOf(BusinessRuleException.class).hasMessageContaining(reason);
    }
}
