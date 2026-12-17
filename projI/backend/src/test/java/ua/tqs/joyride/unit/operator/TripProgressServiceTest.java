package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static ua.tqs.joyride.unit.support.TestEntities.bookingStatus;
import static ua.tqs.joyride.unit.support.TestEntities.hub;
import static ua.tqs.joyride.unit.support.TestEntities.tripStatus;
import static ua.tqs.joyride.unit.support.TestEntities.vehicleStatus;
import static ua.tqs.joyride.unit.support.TestEntities.withId;
import static ua.tqs.joyride.unit.support.TestUsers.operator;
import static ua.tqs.joyride.unit.support.TestUsers.tourist;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ua.tqs.joyride.unit.support.TestEntities;
import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.operator.TripProgressService;
import ua.tqs.joyride.service.operator.VehicleReservations;
import ua.tqs.joyride.service.telemetry.RoutePoint;
import ua.tqs.joyride.service.telemetry.VehicleCommands;

/**
 * Starting and ending a trip of the operator's company by hand (SCRUM-57). Starting (AC1) needs a SCHEDULED trip with
 * a vehicle and a driver, at the current or a past time, not before the scheduled start; the trip is IN_PROGRESS, the
 * vehicle IN_USE (BR5) and the unpaid bookings expire. Ending (AC2) needs a trip IN_PROGRESS, at the current or a past
 * time after the actual start; the trip is COMPLETED, the vehicle free again (BR5; RESERVED if it has other scheduled
 * trips) and the paid bookings COMPLETED. Only the company's own trips (AC8, BR3). "Now" is 2026-12-02 16:30 UTC; the
 * trip is scheduled from 16:00 to 17:30.
 */
@ExtendWith(MockitoExtension.class)
class TripProgressServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-02T16:30:00Z");
    private static final Instant SCHEDULED_START = Instant.parse("2026-12-02T16:00:00Z");

    @Mock
    private TripRepository trips;

    @Mock
    private VehicleRepository vehicles;

    @Mock
    private DriverRepository drivers;

    @Mock
    private TripStatusRepository tripStatuses;

    @Mock
    private BookingRepository bookings;

    @Mock
    private BookingStatusRepository bookingStatuses;

    @Mock
    private VehicleReservations reservations;

    @Mock
    private VehicleCommands commands;

    @Mock
    private CurrentUserProvider currentUser;

    private TripProgressService service;

    private Company myCompany;
    private Trip trip;
    private Vehicle vehicle;
    private Driver driver;

    @BeforeEach
    void setUp() {
        service = new TripProgressService(trips, vehicles, drivers, tripStatuses, bookings, bookingStatuses,
                reservations, commands, currentUser, Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE));
        myCompany = withId(new Company());
        vehicle = vehicle(VehicleState.RESERVED);
        driver = withId(new Driver());
        driver.setFname("Ana");
        driver.setLname("Sample");
        trip = trip(myCompany, TripState.SCHEDULED);
        trip.setVehicle(vehicle);
        trip.setDriver(driver);
        lenient().when(trips.findByIdForUpdate(trip.getId())).thenReturn(Optional.of(trip));
        lenient().when(vehicles.findByIdForUpdate(vehicle.getId())).thenReturn(Optional.of(vehicle));
        lenient().when(drivers.findByIdForUpdate(driver.getId())).thenReturn(Optional.of(driver));
        for (TripState state : TripState.values()) {
            lenient().when(tripStatuses.findByStatus(state)).thenReturn(Optional.of(tripStatus(state)));
        }
        for (BookingState state : BookingState.values()) {
            lenient().when(bookingStatuses.findByStatus(state)).thenReturn(Optional.of(bookingStatus(state)));
        }
    }

    /** AC1: start a scheduled trip that has a vehicle and a driver. */
    @Nested
    class StartTheTrip {

        /**
         * The trip, its vehicle and its driver are locked, in the order of a trip assignment: two trips can't start
         * with the same vehicle or driver, nor a tourist book one while it starts (BookingService locks the trip).
         */
        @Test
        void locksTheTripThenItsVehicleThenItsDriver() {
            loggedInAsOperatorOf(myCompany);

            service.startTrip(trip.getId(), NOW);

            InOrder order = inOrder(trips, vehicles, drivers);
            order.verify(trips).findByIdForUpdate(trip.getId());
            order.verify(vehicles).findByIdForUpdate(vehicle.getId());
            order.verify(drivers).findByIdForUpdate(driver.getId());
            verify(trips, never()).findById(any());
        }

        @Test
        void changesTheTripToInProgressWithTheActualStartEntered() {
            loggedInAsOperatorOf(myCompany);
            Instant startedAt = Instant.parse("2026-12-02T16:05:00Z");

            CompanyTripResponse started = service.startTrip(trip.getId(), startedAt);

            assertThat(trip.getStatus().getStatus()).isEqualTo(TripState.IN_PROGRESS);
            assertThat(trip.getActualStart()).isEqualTo(startedAt);
            assertThat(started.state()).isEqualTo(TripState.IN_PROGRESS);
            assertThat(started.actualStart()).isEqualTo(startedAt);
            assertThat(started.actualEnd()).isNull();
        }

        @Test
        void acceptsTheCurrentTime() {
            loggedInAsOperatorOf(myCompany);

            service.startTrip(trip.getId(), NOW);

            assertThat(trip.getActualStart()).isEqualTo(NOW);
        }

        @Test
        void acceptsExactlyTheScheduledStart() {
            loggedInAsOperatorOf(myCompany);

            service.startTrip(trip.getId(), SCHEDULED_START);

            assertThat(trip.getActualStart()).isEqualTo(SCHEDULED_START);
        }

        @Test
        void putsTheVehicleInUse() { // BR5: RESERVED -> IN_USE
            loggedInAsOperatorOf(myCompany);

            service.startTrip(trip.getId(), NOW);

            verify(reservations).startUsing(vehicle);
        }

        /** SCRUM-429 AC3: the vehicle is unlocked, once the start is committed. */
        @Test
        void unlocksTheVehicleOnceTheStartIsCommitted() {
            loggedInAsOperatorOf(myCompany);

            service.startTrip(trip.getId(), NOW);

            verify(commands).unlockAfterCommit(vehicle, List.of());
            verify(commands, never()).lockAfterCommit(any());
        }

        /** SCRUM-432: the vehicle rides the trip's route, its stops in order. */
        @Test
        void theUnlockCarriesTheTripsRoute() {
            trip.setRoute("""
                    {"stops": [{"name": "Canal Central", "lat": 40.641100, "lon": -8.653600},
                                {"name": "Costa Nova", "lat": 40.612500, "lon": -8.749200}]}""");
            loggedInAsOperatorOf(myCompany);

            service.startTrip(trip.getId(), NOW);

            verify(commands).unlockAfterCommit(vehicle, List.of(
                    new RoutePoint(new BigDecimal("40.641100"), new BigDecimal("-8.653600")),
                    new RoutePoint(new BigDecimal("40.612500"), new BigDecimal("-8.749200"))));
        }

        /** A stop without coordinates cannot be ridden: the simulator would drop the whole route. */
        @Test
        void aStopWithoutCoordinatesIsLeftOutOfTheRoute() {
            trip.setRoute("""
                    {"stops": [{"name": "Canal Central", "lat": 40.641100, "lon": -8.653600},
                                {"name": "Somewhere", "lat": null, "lon": -8.700000},
                                {"name": "Costa Nova", "lat": 40.612500, "lon": -8.749200}]}""");
            loggedInAsOperatorOf(myCompany);

            service.startTrip(trip.getId(), NOW);

            verify(commands).unlockAfterCommit(vehicle, List.of(
                    new RoutePoint(new BigDecimal("40.641100"), new BigDecimal("-8.653600")),
                    new RoutePoint(new BigDecimal("40.612500"), new BigDecimal("-8.749200"))));
        }

        @Test
        void aTripThatCannotStartSendsNoCommand() {
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.startTrip(trip.getId(), NOW.plusSeconds(1)))
                    .isInstanceOf(BusinessRuleException.class);
            verifyNoInteractions(commands);
        }

        @Test
        void expiresTheUnpaidBookings() { // agreed with the PO: nobody can pay for a trip that already started
            loggedInAsOperatorOf(myCompany);
            Booking unpaid = booking(BookingState.PENDING_PAYMENT);
            when(bookings.findByTripIdAndStatusStatusIn(trip.getId(), List.of(BookingState.PENDING_PAYMENT)))
                    .thenReturn(List.of(unpaid));

            service.startTrip(trip.getId(), NOW);

            assertThat(unpaid.getStatus().getStatus()).isEqualTo(BookingState.EXPIRED);
        }

        @Test
        void refusesATimeInTheFuture() {
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.startTrip(trip.getId(), NOW.plusSeconds(1)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("cannot be in the future");
            assertTripUntouched(TripState.SCHEDULED);
        }

        @Test
        void refusesATimeBeforeTheScheduledStart() { // agreed with the PO
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.startTrip(trip.getId(), SCHEDULED_START.minusSeconds(1)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("before the scheduled start");
            assertTripUntouched(TripState.SCHEDULED);
        }

        @Test
        void refusesWithoutATime() {
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.startTrip(trip.getId(), null))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("actual start");
            assertTripUntouched(TripState.SCHEDULED);
        }

        @Test
        void refusesATripWithoutAVehicle() {
            loggedInAsOperatorOf(myCompany);
            trip.setVehicle(null);

            assertThatThrownBy(() -> service.startTrip(trip.getId(), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("vehicle and a driver");
            assertTripUntouched(TripState.SCHEDULED);
        }

        @Test
        void refusesATripWithoutADriver() {
            loggedInAsOperatorOf(myCompany);
            trip.setDriver(null);

            assertThatThrownBy(() -> service.startTrip(trip.getId(), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("vehicle and a driver");
            assertTripUntouched(TripState.SCHEDULED);
        }

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"AVAILABLE", "RESERVED"})
        void acceptsAVehicleThatIsFree(VehicleState state) {
            loggedInAsOperatorOf(myCompany);
            vehicle.setStatus(vehicleStatus(state));

            service.startTrip(trip.getId(), NOW);

            assertThat(trip.getStatus().getStatus()).isEqualTo(TripState.IN_PROGRESS);
        }

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"IN_USE", "UNDER_MAINTENANCE", "INACTIVE", "RETIRED"})
        void refusesAVehicleThatIsNotFree(VehicleState state) {
            loggedInAsOperatorOf(myCompany);
            vehicle.setStatus(vehicleStatus(state));

            assertThatThrownBy(() -> service.startTrip(trip.getId(), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("BUS-01");
            assertTripUntouched(TripState.SCHEDULED);
            verify(reservations, never()).startUsing(any());
        }

        @Test
        void refusesADriverOnAnotherTripInProgress() {
            loggedInAsOperatorOf(myCompany);
            when(trips.existsByDriverIdAndStatusStatusAndIdNot(driver.getId(), TripState.IN_PROGRESS, trip.getId()))
                    .thenReturn(true);

            assertThatThrownBy(() -> service.startTrip(trip.getId(), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("Ana Sample");
            assertTripUntouched(TripState.SCHEDULED);
            verify(reservations, never()).startUsing(any());
        }

        @ParameterizedTest
        @EnumSource(value = TripState.class, names = {"IN_PROGRESS", "COMPLETED", "CANCELLED"})
        void refusesATripThatIsNotScheduled(TripState state) {
            loggedInAsOperatorOf(myCompany);
            trip.getStatus().setStatus(state);

            assertThatThrownBy(() -> service.startTrip(trip.getId(), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("scheduled");
            assertThat(trip.getStatus().getStatus()).isEqualTo(state);
            assertThat(trip.getActualStart()).isNull();
        }
    }

    /** AC2: end a trip in progress. */
    @Nested
    class EndTheTrip {

        private final Instant startedAt = Instant.parse("2026-12-02T16:05:00Z");

        @BeforeEach
        void inProgress() {
            trip.setStatus(tripStatus(TripState.IN_PROGRESS));
            trip.setActualStart(startedAt);
            vehicle.setStatus(vehicleStatus(VehicleState.IN_USE));
        }

        @Test
        void changesTheTripToCompletedWithTheActualEndEntered() {
            loggedInAsOperatorOf(myCompany);
            Instant endedAt = Instant.parse("2026-12-02T16:25:00Z");

            CompanyTripResponse ended = service.endTrip(trip.getId(), endedAt);

            assertThat(trip.getStatus().getStatus()).isEqualTo(TripState.COMPLETED);
            assertThat(trip.getActualEnd()).isEqualTo(endedAt);
            assertThat(trip.getActualStart()).isEqualTo(startedAt);
            assertThat(ended.state()).isEqualTo(TripState.COMPLETED);
            assertThat(ended.actualEnd()).isEqualTo(endedAt);
        }

        @Test
        void acceptsTheCurrentTime() {
            loggedInAsOperatorOf(myCompany);

            service.endTrip(trip.getId(), NOW);

            assertThat(trip.getActualEnd()).isEqualTo(NOW);
        }

        @Test
        void freesTheVehicle() { // BR5: IN_USE -> AVAILABLE, or RESERVED if it has other scheduled trips
            loggedInAsOperatorOf(myCompany);

            service.endTrip(trip.getId(), NOW);

            verify(reservations).finishUsing(vehicle, trip.getId());
        }

        /** SCRUM-429 AC5: the vehicle is locked, once the end is committed. */
        @Test
        void locksTheVehicleOnceTheEndIsCommitted() {
            loggedInAsOperatorOf(myCompany);

            service.endTrip(trip.getId(), NOW);

            verify(commands).lockAfterCommit(vehicle);
            verify(commands, never()).unlockAfterCommit(any(), any());
        }

        @Test
        void keepsTheDriverOnTheTripSoTheRecordStaysComplete() { // a COMPLETED trip no longer clashes with others
            loggedInAsOperatorOf(myCompany);

            service.endTrip(trip.getId(), NOW);

            assertThat(trip.getDriver()).isSameAs(driver);
            assertThat(trip.getVehicle()).isSameAs(vehicle);
        }

        @Test
        void completesThePaidBookings() { // agreed with the PO
            loggedInAsOperatorOf(myCompany);
            Booking paid = booking(BookingState.CONFIRMED);
            when(bookings.findByTripIdAndStatusStatusIn(trip.getId(), List.of(BookingState.CONFIRMED)))
                    .thenReturn(List.of(paid));

            service.endTrip(trip.getId(), NOW);

            assertThat(paid.getStatus().getStatus()).isEqualTo(BookingState.COMPLETED);
        }

        @Test
        void aTripWithoutAVehicleHasNothingToFree() {
            loggedInAsOperatorOf(myCompany);
            trip.setVehicle(null);

            service.endTrip(trip.getId(), NOW);

            assertThat(trip.getStatus().getStatus()).isEqualTo(TripState.COMPLETED);
            verify(reservations, never()).finishUsing(any(), any());
            verifyNoInteractions(commands);
        }

        @Test
        void refusesATimeInTheFuture() {
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.endTrip(trip.getId(), NOW.plusSeconds(1)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("cannot be in the future");
            assertTripUntouched(TripState.IN_PROGRESS);
        }

        @Test
        void refusesAnEndAtTheActualStart() {
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.endTrip(trip.getId(), startedAt))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("after the actual start");
            assertTripUntouched(TripState.IN_PROGRESS);
        }

        @Test
        void locksTheTripThenItsVehicle() {
            loggedInAsOperatorOf(myCompany);

            service.endTrip(trip.getId(), NOW);

            InOrder order = inOrder(trips, vehicles);
            order.verify(trips).findByIdForUpdate(trip.getId());
            order.verify(vehicles).findByIdForUpdate(vehicle.getId());
            verify(trips, never()).findById(any());
        }

        /** A trip in progress that got there some other way (e.g. a data fix) may have no start recorded. */
        @Test
        void refusesATripWithoutAnActualStartRecorded() {
            loggedInAsOperatorOf(myCompany);
            trip.setActualStart(null);

            assertThatThrownBy(() -> service.endTrip(trip.getId(), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The trip has no actual start recorded: give its actual start first.");
            assertThat(trip.getStatus().getStatus()).isEqualTo(TripState.IN_PROGRESS);
            assertThat(trip.getActualEnd()).isNull();
        }

        @Test
        void refusesWithoutATime() {
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.endTrip(trip.getId(), null))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("actual end");
            assertTripUntouched(TripState.IN_PROGRESS);
        }

        @ParameterizedTest
        @EnumSource(value = TripState.class, names = {"SCHEDULED", "COMPLETED", "CANCELLED"})
        void refusesATripThatIsNotInProgress(TripState state) {
            loggedInAsOperatorOf(myCompany);
            trip.getStatus().setStatus(state);

            assertThatThrownBy(() -> service.endTrip(trip.getId(), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("in progress");
            assertThat(trip.getStatus().getStatus()).isEqualTo(state);
            assertThat(trip.getActualEnd()).isNull();
        }
    }

    /** AC8 (BR3): only the company's own trips. */
    @Nested
    class WhichTrips {

        @Test
        void refusesToStartATripOfAnotherCompany() {
            loggedInAsOperatorOf(withId(new Company()));

            assertThatThrownBy(() -> service.startTrip(trip.getId(), NOW)).isInstanceOf(ForbiddenException.class);
            assertTripUntouched(TripState.SCHEDULED);
        }

        @Test
        void refusesToEndATripOfAnotherCompany() {
            trip.setStatus(tripStatus(TripState.IN_PROGRESS));
            loggedInAsOperatorOf(withId(new Company()));

            assertThatThrownBy(() -> service.endTrip(trip.getId(), NOW)).isInstanceOf(ForbiddenException.class);
            assertThat(trip.getStatus().getStatus()).isEqualTo(TripState.IN_PROGRESS);
            assertThat(trip.getActualEnd()).isNull();
        }

        @Test
        void refusesATripThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            UUID missing = UUID.randomUUID();
            when(trips.findByIdForUpdate(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.startTrip(missing, NOW)).isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> service.endTrip(missing, NOW)).isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void refusesAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(tourist(USER_ID));

            assertThatThrownBy(() -> service.startTrip(trip.getId(), NOW)).isInstanceOf(ForbiddenException.class)
                    .hasMessage("Only operators can manage trips.");
        }
    }

    private void assertTripUntouched(TripState state) {
        assertThat(trip.getStatus().getStatus()).isEqualTo(state);
        if (state == TripState.SCHEDULED) {
            assertThat(trip.getActualStart()).isNull();
            verify(reservations, never()).startUsing(any());
        }
        assertThat(trip.getActualEnd()).isNull();
        verify(reservations, never()).finishUsing(any(), any());
    }

    private void loggedInAsOperatorOf(Company company) {
        when(currentUser.currentUser())
                .thenReturn(operator(USER_ID, company));
    }

    private Booking booking(BookingState state) {
        return TestEntities.booking(trip, state, 2, "30.00");
    }

    private static Trip trip(Company company, TripState state) {
        Trip trip = TestEntities.trip(company, hub(company, "Aveiro Hub"), state,
                SCHEDULED_START, Instant.parse("2026-12-02T17:30:00Z"));
        trip.setCapacity(20);
        trip.setPrice(new BigDecimal("15.00"));
        return trip;
    }

    private static Vehicle vehicle(VehicleState state) {
        Vehicle vehicle = withId(new Vehicle());
        vehicle.setCode("BUS-01");
        vehicle.setStatus(vehicleStatus(state));
        return vehicle;
    }
}
