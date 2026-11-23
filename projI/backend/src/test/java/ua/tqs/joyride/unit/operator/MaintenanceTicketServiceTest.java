package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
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

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.operator.MaintenanceTicketRequest;
import ua.tqs.joyride.dto.operator.MaintenanceTicketResponse;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.MaintenanceTicketStatus;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.NotificationService;
import ua.tqs.joyride.service.operator.MaintenanceTicketService;
import ua.tqs.joyride.service.operator.OutOfServiceTrips;

/**
 * Opening a maintenance ticket with an SLA deadline (SCRUM-66): the ticket is OPEN, linked to the vehicle and the
 * operator's company, its deadline follows the priority (BR29), and the vehicle goes UNDER_MAINTENANCE (BR5), leaving
 * its scheduled trips (agreed with the PO, as in SCRUM-56). Only the operator's own vehicles (BR3).
 */
@ExtendWith(MockitoExtension.class)
class MaintenanceTicketServiceTest {

    static final String STATE_REFUSAL = "Only an available, reserved or under-maintenance vehicle can get a "
            + "maintenance ticket; this vehicle is %s.";

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private MaintenanceTicketRepository tickets;

    @Mock
    private MaintenanceTicketStatusRepository ticketStatuses;

    @Mock
    private VehicleRepository vehicles;

    @Mock
    private VehicleStatusRepository vehicleStatuses;

    @Mock
    private TripRepository trips;

    @Mock
    private BookingRepository bookings;

    @Mock
    private NotificationService notifications;

    @Mock
    private CurrentUserProvider currentUser;

    private MaintenanceTicketService service;

    private Company myCompany;
    private Company otherCompany;
    private final Map<VehicleState, VehicleStatus> seededVehicleStatuses = new EnumMap<>(VehicleState.class);
    private final Map<MaintenanceTicketState, MaintenanceTicketStatus> seededTicketStatuses =
            new EnumMap<>(MaintenanceTicketState.class);

    @BeforeEach
    void setUp() {
        service = new MaintenanceTicketService(tickets, ticketStatuses, vehicles, vehicleStatuses,
                new OutOfServiceTrips(trips, bookings, notifications), currentUser,
                Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE));
        myCompany = company();
        otherCompany = company();
        for (VehicleState state : VehicleState.values()) {
            VehicleStatus status = new VehicleStatus();
            ReflectionTestUtils.setField(status, "id", UUID.randomUUID());
            status.setStatus(state);
            seededVehicleStatuses.put(state, status);
            lenient().when(vehicleStatuses.findByStatus(state)).thenReturn(Optional.of(status));
        }
        for (MaintenanceTicketState state : MaintenanceTicketState.values()) {
            MaintenanceTicketStatus status = new MaintenanceTicketStatus();
            ReflectionTestUtils.setField(status, "id", UUID.randomUUID());
            status.setStatus(state);
            seededTicketStatuses.put(state, status);
            lenient().when(ticketStatuses.findByStatus(state)).thenReturn(Optional.of(status));
        }
        lenient().when(tickets.save(any(MaintenanceTicket.class))).thenAnswer(invocation -> {
            MaintenanceTicket ticket = invocation.getArgument(0);
            ReflectionTestUtils.setField(ticket, "id", UUID.randomUUID());
            return ticket;
        });
    }

    /** AC1, AC3: an available or reserved vehicle gets an OPEN ticket and goes UNDER_MAINTENANCE. */
    @Nested
    class OpenATicket {

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"AVAILABLE", "RESERVED"})
        void createsAnOpenTicketAndPutsTheVehicleUnderMaintenance(VehicleState state) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, state);

            MaintenanceTicketResponse opened = service.open(request(vehicle, MaintenancePriority.HIGH));

            assertThat(opened.id()).isNotNull();
            assertThat(opened.state()).isEqualTo(MaintenanceTicketState.OPEN);
            assertThat(opened.vehicleId()).isEqualTo(vehicle.getId());
            assertThat(opened.vehicleCode()).isEqualTo("VH-0001");
            assertThat(opened.title()).isEqualTo("Flat tyre");
            assertThat(opened.description()).isEqualTo("Front left tyre is flat");
            assertThat(opened.priority()).isEqualTo(MaintenancePriority.HIGH);
            assertThat(opened.openedAt()).isEqualTo(NOW);
            assertThat(opened.overdue()).isFalse();
            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.UNDER_MAINTENANCE);
        }

        @Test
        void savesTheTicketLinkedToTheVehicleAndTheOperatorsCompany() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.AVAILABLE);

            service.open(request(vehicle, MaintenancePriority.MEDIUM));

            MaintenanceTicket saved = savedTicket();
            assertThat(saved.getVehicle()).isSameAs(vehicle);
            assertThat(saved.getCompany().getId()).isEqualTo(myCompany.getId());
            assertThat(saved.getStatus().getStatus()).isEqualTo(MaintenanceTicketState.OPEN);
            assertThat(saved.getTitle()).isEqualTo("Flat tyre");
            assertThat(saved.getDescription()).isEqualTo("Front left tyre is flat");
            assertThat(saved.getPriority()).isEqualTo(MaintenancePriority.MEDIUM);
            assertThat(saved.getOpenedAt()).isEqualTo(NOW);
            assertThat(saved.getSlaDeadline()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
        }

        @Test
        void locksTheVehicleWhileItChangesItsState() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.AVAILABLE);

            service.open(request(vehicle, MaintenancePriority.LOW));

            verify(vehicles).findByIdForUpdate(vehicle.getId());
        }

        /** The order of a trip assignment (trip, then vehicle), so the two never deadlock (SCRUM-56). */
        @Test
        void locksTheVehiclesTripsBeforeTheVehicle() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.RESERVED);

            service.open(request(vehicle, MaintenancePriority.LOW));

            InOrder order = inOrder(trips, vehicles);
            order.verify(trips).findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED);
            order.verify(vehicles).findByIdForUpdate(vehicle.getId());
            order.verify(trips).findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED);
        }

        @Test
        void acceptsATicketWithoutADescription() { // AC8: only the title and the priority are required
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.AVAILABLE);

            MaintenanceTicketResponse opened = service.open(
                    new MaintenanceTicketRequest(vehicle.getId(), "Flat tyre", null, MaintenancePriority.LOW));

            assertThat(opened.description()).isNull();
            assertThat(savedTicket().getDescription()).isNull();
        }

        @Test
        void trimsTheTitle() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.AVAILABLE);

            MaintenanceTicketResponse opened = service.open(
                    new MaintenanceTicketRequest(vehicle.getId(), "  Flat tyre  ", null, MaintenancePriority.LOW));

            assertThat(opened.title()).isEqualTo("Flat tyre");
        }
    }

    /** AC2, BR29: the SLA deadline is the opening time plus 4 h, 24 h or 72 h. */
    @Nested
    class SlaDeadline {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
            "HIGH,   2026-12-01T14:00:00Z",
            "MEDIUM, 2026-12-02T10:00:00Z",
            "LOW,    2026-12-04T10:00:00Z",
        })
        void followsThePriority(MaintenancePriority priority, Instant deadline) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.AVAILABLE);

            MaintenanceTicketResponse opened = service.open(request(vehicle, priority));

            assertThat(opened.slaDeadline()).isEqualTo(deadline);
        }
    }

    /** Agreed with the PO: a vehicle going into maintenance leaves its scheduled trips, which keep their driver. */
    @Nested
    class ScheduledTrips {

        @Test
        void aReservedVehicleLeavesItsScheduledTripsWhichKeepTheirDriver() { // AC3
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.RESERVED);
            Driver driver = new Driver();
            Trip first = tripWith(vehicle, driver);
            Trip second = tripWith(vehicle, null);
            when(trips.findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED))
                    .thenReturn(List.of(first, second));

            service.open(request(vehicle, MaintenancePriority.HIGH));

            assertThat(first.getVehicle()).isNull();
            assertThat(second.getVehicle()).isNull();
            assertThat(first.getDriver()).isSameAs(driver);
        }

        @Test
        void aRefusedTicketLeavesTheTripsAlone() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.INACTIVE);

            Trip trip = tripWith(vehicle, null);
            lenient().when(trips.findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED))
                    .thenReturn(List.of(trip));

            assertThatThrownBy(() -> service.open(request(vehicle, MaintenancePriority.HIGH)))
                    .isInstanceOf(BusinessRuleException.class);

            assertThat(trip.getVehicle()).isSameAs(vehicle);
            verify(notifications, never()).notifyTourist(any(), any(), any());
        }

        /** SCRUM-56, agreed with the PO: the tourists who booked the trips are told; their bookings stay. */
        @Test
        void tellsTheTouristsWhoBookedTheTrips() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.RESERVED);
            Trip trip = tripWith(vehicle, null);
            trip.setTitle("Ria at sunset");
            trip.setScheduledStart(Instant.parse("2026-12-02T16:00:00Z"));
            Booking booked = new Booking();
            when(trips.findByVehicleIdAndStatusForUpdate(vehicle.getId(), TripState.SCHEDULED))
                    .thenReturn(List.of(trip));
            when(bookings.findByTripIdAndStatusStatusIn(trip.getId(),
                    List.of(BookingState.PENDING_PAYMENT, BookingState.CONFIRMED))).thenReturn(List.of(booked));

            service.open(request(vehicle, MaintenancePriority.HIGH));

            verify(notifications).notifyTourist(eq(booked), eq(NotificationType.TRIP_VEHICLE_WITHDRAWN),
                    contains("Ria at sunset"));
        }
    }

    /** AC5: another ticket for a vehicle already under maintenance; the vehicle stays UNDER_MAINTENANCE. */
    @Nested
    class VehicleAlreadyUnderMaintenance {

        @Test
        void createsAnotherOpenTicket() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);

            MaintenanceTicketResponse opened = service.open(request(vehicle, MaintenancePriority.LOW));

            assertThat(opened.state()).isEqualTo(MaintenanceTicketState.OPEN);
            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.UNDER_MAINTENANCE);
            verify(tickets).save(any(MaintenanceTicket.class));
        }
    }

    /** AC6: a vehicle in use, inactive or retired can't get a ticket; nothing is saved and its state stays. */
    @Nested
    class RefusedStates {

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"IN_USE", "INACTIVE", "RETIRED"})
        void refusesTheTicket(VehicleState state) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, state);

            assertThatThrownBy(() -> service.open(request(vehicle, MaintenancePriority.HIGH)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage(STATE_REFUSAL.formatted(state));

            assertThat(vehicle.getStatus().getStatus()).isEqualTo(state);
            verify(tickets, never()).save(any());
        }
    }

    /** AC7, BR3: only the operator's own vehicles. */
    @Nested
    class OwnCompanyOnly {

        @Test
        void refusesAVehicleOfAnotherCompany() {
            loggedInAsOperatorOf(myCompany);
            Vehicle theirs = vehicleOf(otherCompany, VehicleState.AVAILABLE);

            assertThatThrownBy(() -> service.open(request(theirs, MaintenancePriority.HIGH)))
                    .isInstanceOf(ForbiddenException.class);

            assertThat(theirs.getStatus().getStatus()).isEqualTo(VehicleState.AVAILABLE);
            verify(tickets, never()).save(any());
        }

        @Test
        void checksTheCompanyBeforeTheVehicleState() {
            loggedInAsOperatorOf(myCompany);
            Vehicle theirs = vehicleOf(otherCompany, VehicleState.RETIRED);

            assertThatThrownBy(() -> service.open(request(theirs, MaintenancePriority.HIGH)))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void refusesAVehicleThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            UUID missing = UUID.randomUUID();
            when(vehicles.findByIdForUpdate(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.open(
                    new MaintenanceTicketRequest(missing, "Flat tyre", null, MaintenancePriority.HIGH)))
                    .isInstanceOf(ResourceNotFoundException.class);
            verify(tickets, never()).save(any());
        }

        @Test
        void refusesAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.open(
                    new MaintenanceTicketRequest(UUID.randomUUID(), "Flat tyre", null, MaintenancePriority.HIGH)))
                    .isInstanceOf(ForbiddenException.class);
            verify(vehicles, never()).findByIdForUpdate(any());
        }

        @Test
        void refusesToListForAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.list(Set.of())).isInstanceOf(ForbiddenException.class);
        }
    }

    /** AC1: the company's list of open tickets; OPEN, ASSIGNED and IN_PROGRESS are open, and a filter narrows it. */
    @Nested
    class CompanyList {

        @Test
        void listsTheOpenTicketsOfTheOperatorsCompanyByDefault() {
            loggedInAsOperatorOf(myCompany);
            MaintenanceTicket ticket = ticket(vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE),
                    MaintenanceTicketState.OPEN, Instant.parse("2026-12-01T14:00:00Z"));
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Collection<MaintenanceTicketState>> states = ArgumentCaptor.forClass(Collection.class);
            when(tickets.findByCompanyIdAndStatusStatusInOrderBySlaDeadlineAsc(eq(myCompany.getId()),
                    states.capture())).thenReturn(List.of(ticket));

            List<MaintenanceTicketResponse> listed = service.list(Set.of());

            assertThat(states.getValue()).containsExactlyInAnyOrder(MaintenanceTicketState.OPEN,
                    MaintenanceTicketState.ASSIGNED, MaintenanceTicketState.IN_PROGRESS);
            assertThat(listed).singleElement().satisfies(listedTicket -> {
                assertThat(listedTicket.id()).isEqualTo(ticket.getId());
                assertThat(listedTicket.state()).isEqualTo(MaintenanceTicketState.OPEN);
                assertThat(listedTicket.vehicleCode()).isEqualTo("VH-0001");
            });
        }

        @Test
        void listsTheOpenTicketsWhenNoFilterIsGiven() {
            loggedInAsOperatorOf(myCompany);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Collection<MaintenanceTicketState>> states = ArgumentCaptor.forClass(Collection.class);
            when(tickets.findByCompanyIdAndStatusStatusInOrderBySlaDeadlineAsc(eq(myCompany.getId()),
                    states.capture())).thenReturn(List.of());

            service.list(null);

            assertThat(states.getValue()).containsExactlyInAnyOrder(MaintenanceTicketState.OPEN,
                    MaintenanceTicketState.ASSIGNED, MaintenanceTicketState.IN_PROGRESS);
        }

        @Test
        void filtersByTheStatesGiven() {
            loggedInAsOperatorOf(myCompany);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Collection<MaintenanceTicketState>> states = ArgumentCaptor.forClass(Collection.class);
            when(tickets.findByCompanyIdAndStatusStatusInOrderBySlaDeadlineAsc(eq(myCompany.getId()),
                    states.capture())).thenReturn(List.of());

            service.list(Set.of(MaintenanceTicketState.ASSIGNED));

            assertThat(states.getValue()).containsExactly(MaintenanceTicketState.ASSIGNED);
        }

        @Test
        void flagsTheTicketsPastTheirDeadline() { // agreed with the PO: overdue only after the deadline (BR30)
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket late = ticket(vehicle, MaintenanceTicketState.OPEN, NOW.minusSeconds(1));
            MaintenanceTicket dueNow = ticket(vehicle, MaintenanceTicketState.OPEN, NOW);
            MaintenanceTicket onTime = ticket(vehicle, MaintenanceTicketState.OPEN, NOW.plusSeconds(3600));
            when(tickets.findByCompanyIdAndStatusStatusInOrderBySlaDeadlineAsc(eq(myCompany.getId()),
                    anyCollection())).thenReturn(List.of(late, dueNow, onTime));

            List<MaintenanceTicketResponse> listed = service.list(Set.of());

            assertThat(listed).extracting(MaintenanceTicketResponse::overdue).containsExactly(true, false, false);
        }
    }

    private MaintenanceTicketRequest request(Vehicle vehicle, MaintenancePriority priority) {
        return new MaintenanceTicketRequest(vehicle.getId(), "Flat tyre", "Front left tyre is flat", priority);
    }

    private MaintenanceTicket savedTicket() {
        ArgumentCaptor<MaintenanceTicket> saved = ArgumentCaptor.forClass(MaintenanceTicket.class);
        verify(tickets).save(saved.capture());
        return saved.getValue();
    }

    private void loggedInAsOperatorOf(Company company) {
        when(currentUser.currentUser())
                .thenReturn(new CurrentUser(USER_ID, company.getId(), Set.of(Role.OPERATOR)));
    }

    /** A vehicle the repository finds (and locks) by id, with the seeded status of the given state. */
    private Vehicle vehicleOf(Company company, VehicleState state) {
        Vehicle vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", UUID.randomUUID());
        vehicle.setCode("VH-0001");
        vehicle.setCompany(company);
        vehicle.setStatus(seededVehicleStatuses.get(state));
        lenient().when(vehicles.findByIdForUpdate(vehicle.getId())).thenReturn(Optional.of(vehicle));
        return vehicle;
    }

    private MaintenanceTicket ticket(Vehicle vehicle, MaintenanceTicketState state, Instant deadline) {
        MaintenanceTicket ticket = new MaintenanceTicket();
        ReflectionTestUtils.setField(ticket, "id", UUID.randomUUID());
        ticket.setVehicle(vehicle);
        ticket.setCompany(vehicle.getCompany());
        ticket.setTitle("Flat tyre");
        ticket.setPriority(MaintenancePriority.HIGH);
        ticket.setOpenedAt(deadline.minusSeconds(4 * 3600));
        ticket.setSlaDeadline(deadline);
        ticket.setStatus(seededTicketStatuses.get(state));
        return ticket;
    }

    private static Trip tripWith(Vehicle vehicle, Driver driver) {
        Trip trip = new Trip();
        ReflectionTestUtils.setField(trip, "id", UUID.randomUUID());
        trip.setVehicle(vehicle);
        trip.setDriver(driver);
        return trip;
    }

    private static Company company() {
        Company company = new Company();
        ReflectionTestUtils.setField(company, "id", UUID.randomUUID());
        company.setName("Synthetic Company");
        return company;
    }
}
