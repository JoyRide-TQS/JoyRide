package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.dto.operator.VehicleResponse;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleStatus;
import ua.tqs.joyride.entity.operator.VehicleType;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.NotificationService;
import ua.tqs.joyride.service.operator.OutOfServiceTrips;
import ua.tqs.joyride.service.operator.VehicleService;

/**
 * State changes an operator makes by hand (SCRUM-51), following the vehicle lifecycle (BR5), and BR3
 * (own company only). Bookings, trips, rentals and tickets make the other transitions in their own stories; since
 * SCRUM-66 only opening a maintenance ticket puts a vehicle into maintenance (agreed with the PO).
 */
@ExtendWith(MockitoExtension.class)
class VehicleServiceTest {

    static final String RETIRED_MESSAGE = "A retired vehicle can't change state.";
    static final String IN_USE_MESSAGE = "The vehicle is in use, so its state can't be changed until the use ends.";
    static final String SYSTEM_STATES_MESSAGE =
            "Only bookings, trips and rentals set the RESERVED and IN_USE states.";
    static final String OPEN_TICKET_MESSAGE =
            "The vehicle still has an open maintenance ticket, so it stays in maintenance.";
    static final String REPAIRABLE_MESSAGE = "The vehicle is repairable, so it can't be retired from maintenance.";
    static final String MAINTENANCE_BY_TICKET_MESSAGE =
            "Only opening a maintenance ticket puts a vehicle into maintenance.";

    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private VehicleRepository vehicles;

    @Mock
    private VehicleStatusRepository statuses;

    @Mock
    private MaintenanceTicketRepository tickets;

    @Mock
    private CurrentUserProvider currentUser;

    @Mock
    private TripRepository trips;

    @Mock
    private BookingRepository bookings;

    @Mock
    private NotificationService notifications;

    private VehicleService service;

    private Company myCompany;
    private Company otherCompany;
    private final Map<VehicleState, VehicleStatus> seededStatuses = new EnumMap<>(VehicleState.class);

    @BeforeEach
    void setUp() {
        service = new VehicleService(vehicles, statuses, tickets, currentUser,
                new OutOfServiceTrips(trips, bookings, notifications));
        myCompany = company();
        otherCompany = company();
        for (VehicleState state : VehicleState.values()) {
            VehicleStatus status = new VehicleStatus();
            ReflectionTestUtils.setField(status, "id", UUID.randomUUID());
            status.setStatus(state);
            seededStatuses.put(state, status);
            lenient().when(statuses.findByStatus(state)).thenReturn(Optional.of(status));
        }
    }

    /**
     * SCRUM-56: a vehicle taken out of service (deactivated or retired) no longer runs its scheduled trips; they keep
     * their driver and wait for another vehicle. It is RESERVED only while it has trips. A vehicle sent to maintenance
     * by a ticket leaves them too (SCRUM-66, MaintenanceTicketServiceTest).
     */
    @Nested
    class OutOfServiceVehiclesLeaveTheirTrips {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
            "AVAILABLE,         INACTIVE",
            "INACTIVE,          RETIRED",
        })
        void itsScheduledTripsLoseTheVehicleAndKeepTheirDriver(VehicleState from, VehicleState to) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, from);
            Driver driver = new Driver();
            Trip first = tripWith(vehicle, driver);
            Trip second = tripWith(vehicle, null);
            when(trips.findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED))
                    .thenReturn(List.of(first, second));

            VehicleResponse changed = service.changeState(vehicle.getId(), to);

            assertThat(changed.state()).isEqualTo(to);
            assertThat(first.getVehicle()).isNull();
            assertThat(second.getVehicle()).isNull();
            assertThat(first.getDriver()).isSameAs(driver);
        }

        @Test
        void retiringAVehicleInMaintenanceAlsoLeavesItsTrips() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            vehicle.setRepairable(false);
            Trip trip = tripWith(vehicle, null);
            when(trips.findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED))
                    .thenReturn(List.of(trip));

            service.changeState(vehicle.getId(), VehicleState.RETIRED);

            assertThat(trip.getVehicle()).isNull();
        }

        @Test
        void aVehicleBackInServiceHasNoTripsToLeave() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.INACTIVE);

            service.changeState(vehicle.getId(), VehicleState.AVAILABLE);

            verify(trips, never()).findByVehicleIdAndStatusForUpdate(any(), any());
        }

        @Test
        void aRefusedChangeLeavesTheTripsAlone() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.RESERVED);
            Trip trip = tripWith(vehicle, null);
            lenient().when(trips.findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED))
                    .thenReturn(List.of(trip));

            assertThatThrownBy(() -> service.changeState(vehicle.getId(), VehicleState.INACTIVE))
                    .isInstanceOf(BusinessRuleException.class);

            assertThat(trip.getVehicle()).isSameAs(vehicle);
        }

        /**
         * The trips are locked before the vehicle, in the order of a trip assignment (trip, then vehicle), so the two
         * never deadlock; and they are read again once the vehicle is locked.
         */
        @Test
        void locksTheTripsThenTheVehicle() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.AVAILABLE);

            service.changeState(vehicle.getId(), VehicleState.INACTIVE);

            InOrder order = inOrder(trips, vehicles);
            order.verify(trips).findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED);
            order.verify(vehicles).findByIdForUpdate(vehicle.getId());
            order.verify(trips).findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED);
            verify(vehicles, never()).findById(any());
        }

        @Test
        void aTripAssignedWhileTheChangeWaitedForTheVehicleLeavesItToo() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.AVAILABLE);
            Trip earlier = tripWith(vehicle, null);
            Trip justAssigned = tripWith(vehicle, null);
            when(trips.findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED))
                    .thenReturn(List.of(earlier))
                    .thenReturn(List.of(earlier, justAssigned));

            service.changeState(vehicle.getId(), VehicleState.INACTIVE);

            assertThat(earlier.getVehicle()).isNull();
            assertThat(justAssigned.getVehicle()).isNull();
        }

        /** Agreed with the PO: the tourists who booked the trips are told; their bookings stay as they are. */
        @Test
        void tellsTheTouristsWhoBookedTheTrips() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.AVAILABLE);
            Trip trip = tripWith(vehicle, null);
            trip.setTitle("Ria at sunset");
            trip.setScheduledStart(Instant.parse("2026-12-02T16:00:00Z"));
            Booking paid = new Booking();
            Booking unpaid = new Booking();
            when(trips.findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED))
                    .thenReturn(List.of(trip));
            when(bookings.findByTripIdAndStatusStatusIn(trip.getId(),
                    List.of(BookingState.PENDING_PAYMENT, BookingState.CONFIRMED))).thenReturn(List.of(paid, unpaid));

            service.changeState(vehicle.getId(), VehicleState.INACTIVE);

            String message = "The vehicle of the trip \"Ria at sunset\" on Wed 2 Dec at 16:00 was taken out of "
                    + "service. Your booking stays as it is while the operator assigns another vehicle.";
            verify(notifications).notifyTourist(paid, NotificationType.TRIP_VEHICLE_WITHDRAWN, message);
            verify(notifications).notifyTourist(unpaid, NotificationType.TRIP_VEHICLE_WITHDRAWN, message);
            verify(bookings, never()).save(any());
        }

        @Test
        void aRefusedChangeTellsNobody() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.RESERVED);

            assertThatThrownBy(() -> service.changeState(vehicle.getId(), VehicleState.INACTIVE))
                    .isInstanceOf(BusinessRuleException.class);

            verify(notifications, never()).notifyTourist(any(), any(), any());
        }

        @Test
        void aChangeBackInServiceOnlyLocksTheVehicle() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.INACTIVE);

            service.changeState(vehicle.getId(), VehicleState.AVAILABLE);

            verify(vehicles).findByIdForUpdate(vehicle.getId());
            verify(trips, never()).findByVehicleIdAndStatusForUpdate(any(), any());
        }

        private static Trip tripWith(Vehicle vehicle, Driver driver) {
            Trip trip = new Trip();
            ReflectionTestUtils.setField(trip, "id", UUID.randomUUID());
            trip.setVehicle(vehicle);
            trip.setDriver(driver);
            return trip;
        }
    }

    /** Transitions of the lifecycle an operator may make by hand. */
    @Nested
    class AllowedChanges {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
            "INACTIVE,          AVAILABLE",          // AC1: activate
            "AVAILABLE,         INACTIVE",           // AC2: deactivate
            "INACTIVE,          RETIRED",            // AC8: retire
        })
        void changesTheState(VehicleState from, VehicleState to) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, from);

            VehicleResponse changed = service.changeState(vehicle.getId(), to);

            assertThat(changed.state()).isEqualTo(to);
            assertThat(vehicle.getStatus().getStatus()).isEqualTo(to);
        }

        @Test
        void returnsAVehicleFromMaintenanceWithNoOpenTicket() { // AC6
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            when(tickets.existsByVehicleIdAndStatusStatusIn(eq(vehicle.getId()), anyCollection())).thenReturn(false);

            VehicleResponse changed = service.changeState(vehicle.getId(), VehicleState.AVAILABLE);

            assertThat(changed.state()).isEqualTo(VehicleState.AVAILABLE);
        }

        @Test
        void retiresAVehicleInMaintenanceThatIsNotRepairable() { // AC8
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            vehicle.setRepairable(false);

            VehicleResponse changed = service.changeState(vehicle.getId(), VehicleState.RETIRED);

            assertThat(changed.state()).isEqualTo(VehicleState.RETIRED);
        }
    }

    /** AC6/AC7: a ticket is open while it is OPEN, ASSIGNED or IN_PROGRESS. */
    @Nested
    class OpenMaintenanceTicket {

        @Test
        void refusesToReturnAVehicleWithAnOpenTicket() { // AC7
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            when(tickets.existsByVehicleIdAndStatusStatusIn(eq(vehicle.getId()), anyCollection())).thenReturn(true);

            assertRefused(vehicle, VehicleState.AVAILABLE, OPEN_TICKET_MESSAGE);
        }

        @Test
        void countsOpenAssignedAndInProgressTicketsAsOpen() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Collection<MaintenanceTicketState>> open = ArgumentCaptor.forClass(Collection.class);
            when(tickets.existsByVehicleIdAndStatusStatusIn(eq(vehicle.getId()), open.capture())).thenReturn(false);

            service.changeState(vehicle.getId(), VehicleState.AVAILABLE);

            assertThat(open.getValue()).containsExactlyInAnyOrder(
                    MaintenanceTicketState.OPEN, MaintenanceTicketState.ASSIGNED, MaintenanceTicketState.IN_PROGRESS);
        }
    }

    /** Transitions that are not in the lifecycle, or not for an operator to make. */
    @Nested
    class RefusedChanges {

        @Test
        void refusesToRetireARepairableVehicleFromMaintenance() { // AC8
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            vehicle.setRepairable(true);

            assertRefused(vehicle, VehicleState.RETIRED, REPAIRABLE_MESSAGE);
        }

        @ParameterizedTest(name = "{0} -> INACTIVE")
        @CsvSource({"RESERVED", "UNDER_MAINTENANCE"})
        void onlyAnAvailableVehicleCanBeDeactivated(VehicleState from) { // AC3
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, from);

            assertRefused(vehicle, VehicleState.INACTIVE,
                    "Only an available vehicle can be deactivated; this vehicle is " + from + ".");
        }

        @Test
        void aReservedVehicleCannotBeMadeAvailableByHand() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.RESERVED);

            assertRefused(vehicle, VehicleState.AVAILABLE,
                    "Only an inactive vehicle or one in maintenance can be made available; this vehicle is RESERVED.");
        }

        @ParameterizedTest(name = "{0} -> RETIRED")
        @CsvSource({"AVAILABLE", "RESERVED"})
        void onlyAnInactiveOrUnrepairableVehicleCanBeRetired(VehicleState from) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, from);

            assertRefused(vehicle, VehicleState.RETIRED, "Only an inactive vehicle, or one in maintenance that is "
                    + "not repairable, can be retired; this vehicle is " + from + ".");
        }

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"AVAILABLE", "INACTIVE"})
        void refusesTheStateTheVehicleAlreadyHas(VehicleState state) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, state);

            assertRefused(vehicle, state, "The vehicle is already " + state + ".");
        }
    }

    /**
     * AC4, AC5 changed by SCRUM-66 (agreed with the PO): only opening a maintenance ticket puts a vehicle into
     * maintenance, so an operator can't set UNDER_MAINTENANCE by hand from any state; checked after the retired and
     * in-use rules.
     */
    @Nested
    class MaintenanceOnlyByTicket {

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"AVAILABLE", "RESERVED", "INACTIVE", "UNDER_MAINTENANCE"})
        void cannotBeSetByHand(VehicleState from) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, from);

            assertRefused(vehicle, VehicleState.UNDER_MAINTENANCE, MAINTENANCE_BY_TICKET_MESSAGE);
        }

        @Test
        void aRefusedChangeLeavesTheTripsAlone() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.RESERVED);

            assertThatThrownBy(() -> service.changeState(vehicle.getId(), VehicleState.UNDER_MAINTENANCE))
                    .isInstanceOf(BusinessRuleException.class);

            verify(trips, never()).findByVehicleIdAndStatusStatus(any(), any());
        }
    }

    /** AC9: a retired vehicle can't change state; checked before every other rule but BR3. */
    @Nested
    class RetiredVehicle {

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = "RETIRED", mode = EnumSource.Mode.EXCLUDE)
        void cannotChangeToAnyOtherState(VehicleState to) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.RETIRED);

            assertRefused(vehicle, to, RETIRED_MESSAGE);
        }

        @Test
        void cannotBeRetiredAgain() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.RETIRED);

            assertRefused(vehicle, VehicleState.RETIRED, RETIRED_MESSAGE);
        }
    }

    /** AC11: an in-use vehicle can't change state; checked right after the retired rule. */
    @Nested
    class InUseVehicle {

        @ParameterizedTest
        @EnumSource(VehicleState.class)
        void cannotChangeToAnyState(VehicleState to) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.IN_USE);

            assertRefused(vehicle, to, IN_USE_MESSAGE);
        }
    }

    /** AC10: RESERVED and IN_USE are set only by bookings, trips and rentals. */
    @Nested
    class SystemStates {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
            "AVAILABLE,         RESERVED",
            "AVAILABLE,         IN_USE",
            "INACTIVE,          RESERVED",
            "INACTIVE,          IN_USE",
            "RESERVED,          RESERVED",
            "RESERVED,          IN_USE",
            "UNDER_MAINTENANCE, RESERVED",
            "UNDER_MAINTENANCE, IN_USE",
        })
        void cannotBeSetByHand(VehicleState from, VehicleState to) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, from);

            assertRefused(vehicle, to, SYSTEM_STATES_MESSAGE);
        }
    }

    /** BR3 / AC12: an operator only changes their own company's vehicles. */
    @Nested
    class OwnCompanyOnly {

        @Test
        void refusesToChangeAVehicleOfAnotherCompany() {
            loggedInAsOperatorOf(myCompany);
            Vehicle theirs = vehicleOf(otherCompany, VehicleState.AVAILABLE);

            assertThatThrownBy(() -> service.changeState(theirs.getId(), VehicleState.INACTIVE))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(theirs.getStatus().getStatus()).isEqualTo(VehicleState.AVAILABLE);
        }

        @Test
        void checksTheCompanyBeforeTheLifecycle() {
            loggedInAsOperatorOf(myCompany);
            Vehicle theirs = vehicleOf(otherCompany, VehicleState.RETIRED);

            assertThatThrownBy(() -> service.changeState(theirs.getId(), VehicleState.AVAILABLE))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void refusesAVehicleThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            UUID missing = UUID.randomUUID();
            when(vehicles.findByIdForUpdate(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.changeState(missing, VehicleState.INACTIVE))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void refusesAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.changeState(UUID.randomUUID(), VehicleState.INACTIVE))
                    .isInstanceOf(ForbiddenException.class);
            verify(vehicles, never()).findById(any());
        }

        @Test
        void refusesToShowAVehicleOfAnotherCompany() {
            loggedInAsOperatorOf(myCompany);
            Vehicle theirs = vehicleOf(otherCompany, VehicleState.AVAILABLE);

            assertThatThrownBy(() -> service.getVehicle(theirs.getId()))
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    /** The fleet dashboard: the operator's vehicles and their current state. */
    @Nested
    class Fleet {

        @Test
        void listsTheVehiclesOfTheOperatorsCompany() {
            loggedInAsOperatorOf(myCompany);
            Vehicle mine = vehicleOf(myCompany, VehicleState.AVAILABLE);
            when(vehicles.findByCompanyIdOrderByCodeAsc(myCompany.getId())).thenReturn(List.of(mine));

            List<VehicleResponse> fleet = service.listVehicles();

            assertThat(fleet).singleElement().satisfies(vehicle -> {
                assertThat(vehicle.id()).isEqualTo(mine.getId());
                assertThat(vehicle.code()).isEqualTo("VH-0001");
                assertThat(vehicle.type()).isEqualTo(VehicleCategory.KART);
                assertThat(vehicle.hubId()).isEqualTo(mine.getHub().getId());
                assertThat(vehicle.state()).isEqualTo(VehicleState.AVAILABLE);
                assertThat(vehicle.energyLevel()).isEqualByComparingTo("87.50");
                assertThat(vehicle.repairable()).isTrue();
            });
        }

        @Test
        void showsAVehicleOfTheOperatorsCompany() {
            loggedInAsOperatorOf(myCompany);
            Vehicle mine = vehicleOf(myCompany, VehicleState.INACTIVE);

            assertThat(service.getVehicle(mine.getId()).state()).isEqualTo(VehicleState.INACTIVE);
        }

        @Test
        void showsAVehicleWithoutAHubOrType() {
            loggedInAsOperatorOf(myCompany);
            Vehicle mine = vehicleOf(myCompany, VehicleState.INACTIVE);
            mine.setHub(null);
            mine.setType(null);

            VehicleResponse shown = service.getVehicle(mine.getId());

            assertThat(shown.hubId()).isNull();
            assertThat(shown.type()).isNull();
        }

        @Test
        void refusesToListTheFleetForAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.listVehicles()).isInstanceOf(ForbiddenException.class);
        }
    }

    private void assertRefused(Vehicle vehicle, VehicleState to, String message) {
        VehicleState before = vehicle.getStatus().getStatus();

        assertThatThrownBy(() -> service.changeState(vehicle.getId(), to))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessage(message);

        assertThat(vehicle.getStatus().getStatus()).isEqualTo(before);
    }

    private void loggedInAsOperatorOf(Company company) {
        when(currentUser.currentUser())
                .thenReturn(new CurrentUser(USER_ID, company.getId(), Set.of(Role.OPERATOR)));
    }

    /** A vehicle the repository finds by id, locked or not, with the seeded status of the given state. */
    private Vehicle vehicleOf(Company company, VehicleState state) {
        Hub hub = new Hub();
        ReflectionTestUtils.setField(hub, "id", UUID.randomUUID());
        VehicleType kart = new VehicleType();
        kart.setType(VehicleCategory.KART);

        Vehicle vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", UUID.randomUUID());
        vehicle.setCode("VH-0001");
        vehicle.setType(kart);
        vehicle.setHub(hub);
        vehicle.setEnergyLevel(new BigDecimal("87.50"));
        vehicle.setCompany(company);
        vehicle.setStatus(seededStatuses.get(state));
        lenient().when(vehicles.findById(vehicle.getId())).thenReturn(Optional.of(vehicle));
        lenient().when(vehicles.findByIdForUpdate(vehicle.getId())).thenReturn(Optional.of(vehicle));
        return vehicle;
    }

    private static Company company() {
        Company company = new Company();
        ReflectionTestUtils.setField(company, "id", UUID.randomUUID());
        company.setName("Synthetic Company");
        return company;
    }
}
