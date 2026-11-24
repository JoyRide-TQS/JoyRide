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

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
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
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.operator.MaintenanceTicketResponse;
import ua.tqs.joyride.dto.operator.MaintenanceTicketStateRequest;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.MaintenanceOutcome;
import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.MaintenanceTicketStatus;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleStatus;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketOwner;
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
 * Moving a maintenance ticket through its lifecycle (SCRUM-67): assigning it (the "assigned" box), starting the repair,
 * closing it as repaired or not repairable, and cancelling it. Closing records the time and whether the SLA was met
 * (BR30); the vehicle leaves maintenance only when it has no other open ticket (BR30), or is retired when it can't be
 * repaired (BR5). Only the operator's own tickets (BR3). "Now" is 2026-12-01 14:00 UTC.
 */
@ExtendWith(MockitoExtension.class)
class MaintenanceTicketStateServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T14:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final Set<MaintenanceTicketState> OPEN_STATES = Set.of(
            MaintenanceTicketState.OPEN, MaintenanceTicketState.ASSIGNED, MaintenanceTicketState.IN_PROGRESS);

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
    /** The open tickets of each vehicle, as the repository would find them. */
    private final Map<UUID, List<MaintenanceTicket>> ticketsByVehicle = new HashMap<>();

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
        lenient().when(tickets.findByVehicleIdAndStatusStatusIn(any(), anyCollection())).thenAnswer(invocation -> {
            UUID vehicleId = invocation.getArgument(0);
            Collection<MaintenanceTicketState> states = invocation.getArgument(1);
            return ticketsByVehicle.getOrDefault(vehicleId, List.of()).stream()
                    .filter(ticket -> states.contains(ticket.getStatus().getStatus()))
                    .toList();
        });
    }

    /** AC1: closing the last open ticket as repaired makes the vehicle AVAILABLE. */
    @Nested
    class CloseAsRepaired {

        @Test
        void closesTheTicketRecordsTheTimeAndFreesTheVehicle() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, MaintenanceTicketState.IN_PROGRESS, NOW.plusSeconds(3600));

            MaintenanceTicketResponse closed = service.changeState(ticket.getId(), close(MaintenanceOutcome.REPAIRED));

            assertThat(closed.state()).isEqualTo(MaintenanceTicketState.CLOSED);
            assertThat(closed.closedAt()).isEqualTo(NOW);
            assertThat(closed.outcome()).isEqualTo(MaintenanceOutcome.REPAIRED);
            assertThat(closed.vehicleState()).isEqualTo(VehicleState.AVAILABLE);
            assertThat(ticket.getStatus().getStatus()).isEqualTo(MaintenanceTicketState.CLOSED);
            assertThat(ticket.getClosedAt()).isEqualTo(NOW);
            assertThat(ticket.getOutcome()).isEqualTo(MaintenanceOutcome.REPAIRED);
            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.AVAILABLE);
        }

        /** The vehicle before the ticket, as when a ticket is opened, so two operators never deadlock. */
        @ParameterizedTest
        @EnumSource(value = MaintenanceOutcome.class)
        void locksTheVehicleThenTheTicket(MaintenanceOutcome outcome) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, MaintenanceTicketState.IN_PROGRESS, NOW);
            ticketOf(vehicle, MaintenanceTicketState.OPEN, NOW);

            service.changeState(ticket.getId(), close(outcome));

            InOrder order = inOrder(vehicles, tickets);
            order.verify(vehicles).findByIdForUpdate(vehicle.getId());
            order.verify(tickets).findByIdForUpdate(ticket.getId());
            order.verify(tickets).findByVehicleIdAndStatusStatusIn(eq(vehicle.getId()), anyCollection());
        }

        @Test
        void locksTheVehicleThenTheTicketOnAPlainStateChange() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, MaintenanceTicketState.OPEN, NOW);

            service.changeState(ticket.getId(), move(MaintenanceTicketState.ASSIGNED));

            InOrder order = inOrder(vehicles, tickets);
            order.verify(vehicles).findByIdForUpdate(vehicle.getId());
            order.verify(tickets).findByIdForUpdate(ticket.getId());
        }

        @Test
        void aVehicleWithAnotherOpenTicketStaysUnderMaintenance() { // AC4
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket first = ticketOf(vehicle, MaintenanceTicketState.IN_PROGRESS, NOW);
            MaintenanceTicket second = ticketOf(vehicle, MaintenanceTicketState.IN_PROGRESS, NOW);

            MaintenanceTicketResponse closed = service.changeState(first.getId(), close(MaintenanceOutcome.REPAIRED));

            assertThat(closed.state()).isEqualTo(MaintenanceTicketState.CLOSED);
            assertThat(closed.vehicleState()).isEqualTo(VehicleState.UNDER_MAINTENANCE);
            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.UNDER_MAINTENANCE);

            service.changeState(second.getId(), close(MaintenanceOutcome.REPAIRED));

            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.AVAILABLE);
        }

        @ParameterizedTest
        @EnumSource(value = MaintenanceTicketState.class, names = {"OPEN", "ASSIGNED"})
        void anyOtherOpenTicketKeepsTheVehicleUnderMaintenance(MaintenanceTicketState otherState) { // AC4
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, MaintenanceTicketState.IN_PROGRESS, NOW);
            ticketOf(vehicle, otherState, NOW);

            service.changeState(ticket.getId(), close(MaintenanceOutcome.REPAIRED));

            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.UNDER_MAINTENANCE);
        }

        @Test
        void closedAndCancelledTicketsDoNotKeepTheVehicleUnderMaintenance() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, MaintenanceTicketState.IN_PROGRESS, NOW);
            ticketOf(vehicle, MaintenanceTicketState.CLOSED, NOW);
            ticketOf(vehicle, MaintenanceTicketState.CANCELLED, NOW);

            service.changeState(ticket.getId(), close(MaintenanceOutcome.REPAIRED));

            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.AVAILABLE);
        }

        @Test
        void refusesToCloseWithoutSayingWhetherTheVehicleWasRepaired() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, MaintenanceTicketState.IN_PROGRESS, NOW);

            assertThatThrownBy(() -> service.changeState(ticket.getId(),
                    new MaintenanceTicketStateRequest(MaintenanceTicketState.CLOSED, null)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("Say whether the vehicle was repaired to close the ticket.");

            assertUnchanged(ticket, MaintenanceTicketState.IN_PROGRESS, vehicle, VehicleState.UNDER_MAINTENANCE);
        }
    }

    /** AC2, AC3, BR30: closed by the deadline meets the SLA; one second after breaches it. */
    @Nested
    class SlaResult {

        @Test
        void isMetWhenClosedExactlyAtTheDeadline() { // AC2
            loggedInAsOperatorOf(myCompany);
            MaintenanceTicket ticket = ticketOf(vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE),
                    MaintenanceTicketState.IN_PROGRESS, NOW);

            MaintenanceTicketResponse closed = service.changeState(ticket.getId(), close(MaintenanceOutcome.REPAIRED));

            assertThat(closed.slaMet()).isTrue();
            assertThat(ticket.getSlaMet()).isTrue();
        }

        @Test
        void isBreachedWhenClosedOneSecondAfterTheDeadline() { // AC3
            loggedInAsOperatorOf(myCompany);
            MaintenanceTicket ticket = ticketOf(vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE),
                    MaintenanceTicketState.IN_PROGRESS, NOW.minusSeconds(1));

            MaintenanceTicketResponse closed = service.changeState(ticket.getId(), close(MaintenanceOutcome.REPAIRED));

            assertThat(closed.slaMet()).isFalse();
            assertThat(ticket.getSlaMet()).isFalse();
        }

        @Test
        void isUnknownWhileTheTicketIsOpen() {
            loggedInAsOperatorOf(myCompany);
            MaintenanceTicket ticket = ticketOf(vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE),
                    MaintenanceTicketState.OPEN, NOW.minusSeconds(1));

            MaintenanceTicketResponse assigned = service.changeState(ticket.getId(),
                    move(MaintenanceTicketState.ASSIGNED));

            assertThat(assigned.slaMet()).isNull();
            assertThat(assigned.closedAt()).isNull();
        }
    }

    /**
     * AC5: closing as not repairable retires the vehicle and marks it not repairable; its other open tickets are closed
     * too (agreed with the PO), each with its own SLA result.
     */
    @Nested
    class CloseAsNotRepairable {

        @Test
        void retiresTheVehicle() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, MaintenanceTicketState.IN_PROGRESS, NOW);

            MaintenanceTicketResponse closed = service.changeState(ticket.getId(),
                    close(MaintenanceOutcome.NOT_REPAIRABLE));

            assertThat(closed.state()).isEqualTo(MaintenanceTicketState.CLOSED);
            assertThat(closed.closedAt()).isEqualTo(NOW);
            assertThat(closed.outcome()).isEqualTo(MaintenanceOutcome.NOT_REPAIRABLE);
            assertThat(closed.vehicleState()).isEqualTo(VehicleState.RETIRED);
            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.RETIRED);
            assertThat(vehicle.isRepairable()).isFalse();
        }

        @Test
        void closesTheVehiclesOtherOpenTickets() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, MaintenanceTicketState.IN_PROGRESS, NOW);
            MaintenanceTicket open = ticketOf(vehicle, MaintenanceTicketState.OPEN, NOW.plusSeconds(60));
            MaintenanceTicket late = ticketOf(vehicle, MaintenanceTicketState.ASSIGNED, NOW.minusSeconds(60));
            MaintenanceTicket cancelled = ticketOf(vehicle, MaintenanceTicketState.CANCELLED, NOW);

            service.changeState(ticket.getId(), close(MaintenanceOutcome.NOT_REPAIRABLE));

            for (MaintenanceTicket other : List.of(open, late)) {
                assertThat(other.getStatus().getStatus()).isEqualTo(MaintenanceTicketState.CLOSED);
                assertThat(other.getClosedAt()).isEqualTo(NOW);
                assertThat(other.getOutcome()).isEqualTo(MaintenanceOutcome.NOT_REPAIRABLE);
            }
            assertThat(open.getSlaMet()).isTrue();
            assertThat(late.getSlaMet()).isFalse();
            assertThat(cancelled.getStatus().getStatus()).isEqualTo(MaintenanceTicketState.CANCELLED);
            assertThat(cancelled.getClosedAt()).isNull();
        }
    }

    /** The "assigned" box and the start of the repair (the PO's lifecycle diagram). */
    @Nested
    class AssignAndStart {

        @Test
        void assignsAnOpenTicket() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, MaintenanceTicketState.OPEN, NOW);

            MaintenanceTicketResponse assigned = service.changeState(ticket.getId(),
                    move(MaintenanceTicketState.ASSIGNED));

            assertThat(assigned.state()).isEqualTo(MaintenanceTicketState.ASSIGNED);
            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.UNDER_MAINTENANCE);
        }

        @Test
        void unassignsAnAssignedTicket() {
            loggedInAsOperatorOf(myCompany);
            MaintenanceTicket ticket = ticketOf(vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE),
                    MaintenanceTicketState.ASSIGNED, NOW);

            MaintenanceTicketResponse unassigned = service.changeState(ticket.getId(),
                    move(MaintenanceTicketState.OPEN));

            assertThat(unassigned.state()).isEqualTo(MaintenanceTicketState.OPEN);
        }

        @Test
        void startsTheRepairOfAnAssignedTicket() {
            loggedInAsOperatorOf(myCompany);
            MaintenanceTicket ticket = ticketOf(vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE),
                    MaintenanceTicketState.ASSIGNED, NOW);

            MaintenanceTicketResponse started = service.changeState(ticket.getId(),
                    move(MaintenanceTicketState.IN_PROGRESS));

            assertThat(started.state()).isEqualTo(MaintenanceTicketState.IN_PROGRESS);
            assertThat(started.closedAt()).isNull();
        }

        @Test
        void ignoresAnOutcomeWhenNotClosing() {
            loggedInAsOperatorOf(myCompany);
            MaintenanceTicket ticket = ticketOf(vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE),
                    MaintenanceTicketState.OPEN, NOW);

            service.changeState(ticket.getId(),
                    new MaintenanceTicketStateRequest(MaintenanceTicketState.ASSIGNED, MaintenanceOutcome.REPAIRED));

            assertThat(ticket.getOutcome()).isNull();
        }
    }

    /** Cancelling a duplicate or invalid report (OPEN or ASSIGNED); the vehicle leaves maintenance as when closing. */
    @Nested
    class Cancel {

        @ParameterizedTest
        @EnumSource(value = MaintenanceTicketState.class, names = {"OPEN", "ASSIGNED"})
        void cancelsTheTicketAndFreesTheVehicle(MaintenanceTicketState state) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, state, NOW);

            MaintenanceTicketResponse cancelled = service.changeState(ticket.getId(),
                    move(MaintenanceTicketState.CANCELLED));

            assertThat(cancelled.state()).isEqualTo(MaintenanceTicketState.CANCELLED);
            assertThat(cancelled.closedAt()).isNull();
            assertThat(cancelled.slaMet()).isNull();
            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.AVAILABLE);
        }

        @Test
        void aVehicleWithAnotherOpenTicketStaysUnderMaintenance() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, MaintenanceTicketState.OPEN, NOW);
            ticketOf(vehicle, MaintenanceTicketState.IN_PROGRESS, NOW);

            service.changeState(ticket.getId(), move(MaintenanceTicketState.CANCELLED));

            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.UNDER_MAINTENANCE);
        }

        @Test
        void refusesToCancelATicketInProgress() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, MaintenanceTicketState.IN_PROGRESS, NOW);

            assertThatThrownBy(() -> service.changeState(ticket.getId(), move(MaintenanceTicketState.CANCELLED)))
                    .isInstanceOf(BusinessRuleException.class);

            assertUnchanged(ticket, MaintenanceTicketState.IN_PROGRESS, vehicle, VehicleState.UNDER_MAINTENANCE);
        }
    }

    /** AC6, AC7: only a ticket in progress closes; a closed or cancelled one keeps its result. */
    @Nested
    class RefusedChanges {

        @ParameterizedTest
        @EnumSource(value = MaintenanceTicketState.class, names = {"OPEN", "ASSIGNED"})
        void refusesToCloseATicketNotInProgress(MaintenanceTicketState state) { // AC6
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket ticket = ticketOf(vehicle, state, NOW);

            assertThatThrownBy(() -> service.changeState(ticket.getId(), close(MaintenanceOutcome.REPAIRED)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("Only a ticket in progress can be closed; this ticket is " + state + ".");

            assertUnchanged(ticket, state, vehicle, VehicleState.UNDER_MAINTENANCE);
            assertThat(ticket.getClosedAt()).isNull();
        }

        @ParameterizedTest
        @EnumSource(value = MaintenanceTicketState.class, names = {"CLOSED", "CANCELLED"})
        void refusesToCloseAClosedOrCancelledTicketAgain(MaintenanceTicketState state) { // AC7
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.AVAILABLE);
            MaintenanceTicket ticket = ticketOf(vehicle, state, NOW);
            Instant closedAt = state == MaintenanceTicketState.CLOSED ? NOW.minusSeconds(7200) : null;
            Boolean slaMet = state == MaintenanceTicketState.CLOSED ? Boolean.TRUE : null;
            ticket.setClosedAt(closedAt);
            ticket.setSlaMet(slaMet);

            assertThatThrownBy(() -> service.changeState(ticket.getId(), close(MaintenanceOutcome.NOT_REPAIRABLE)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The ticket is " + state + ", so it can't change state.");

            assertUnchanged(ticket, state, vehicle, VehicleState.AVAILABLE);
            assertThat(ticket.getClosedAt()).isEqualTo(closedAt);
            assertThat(ticket.getSlaMet()).isEqualTo(slaMet);
        }
    }

    /** AC8, BR3: only the operator's own tickets. */
    @Nested
    class OwnCompanyOnly {

        @Test
        void refusesATicketOfAnotherCompany() {
            loggedInAsOperatorOf(myCompany);
            Vehicle theirVehicle = vehicleOf(otherCompany, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket theirs = ticketOf(theirVehicle, MaintenanceTicketState.IN_PROGRESS, NOW);

            assertThatThrownBy(() -> service.changeState(theirs.getId(), close(MaintenanceOutcome.REPAIRED)))
                    .isInstanceOf(ForbiddenException.class);

            assertUnchanged(theirs, MaintenanceTicketState.IN_PROGRESS, theirVehicle, VehicleState.UNDER_MAINTENANCE);
            verify(vehicles, never()).findByIdForUpdate(any());
        }

        @Test
        void checksTheCompanyBeforeTheLifecycle() {
            loggedInAsOperatorOf(myCompany);
            MaintenanceTicket theirs = ticketOf(vehicleOf(otherCompany, VehicleState.AVAILABLE),
                    MaintenanceTicketState.CLOSED, NOW);

            assertThatThrownBy(() -> service.changeState(theirs.getId(), close(MaintenanceOutcome.REPAIRED)))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void refusesATicketThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            UUID missing = UUID.randomUUID();
            when(tickets.findOwnerById(missing)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.changeState(missing, close(MaintenanceOutcome.REPAIRED)))
                    .isInstanceOf(ResourceNotFoundException.class);
            verify(vehicles, never()).findByIdForUpdate(any());
        }

        @Test
        void refusesAUserWhoIsNotAnOperator() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.changeState(UUID.randomUUID(), close(MaintenanceOutcome.REPAIRED)))
                    .isInstanceOf(ForbiddenException.class);
            verify(tickets, never()).findByIdForUpdate(any());
        }
    }

    /** The list shows the result of closed tickets (AC9: a closed ticket leaves the open list). */
    @Nested
    class ListedResult {

        @Test
        void showsWhenAClosedTicketWasClosedAndItsSlaResult() {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, VehicleState.AVAILABLE);
            MaintenanceTicket ticket = ticketOf(vehicle, MaintenanceTicketState.CLOSED, NOW.minusSeconds(60));
            ticket.setClosedAt(NOW.minusSeconds(30));
            ticket.setSlaMet(false);
            ticket.setOutcome(MaintenanceOutcome.REPAIRED);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Collection<MaintenanceTicketState>> states = ArgumentCaptor.forClass(Collection.class);
            when(tickets.findByCompanyIdAndStatusStatusInOrderBySlaDeadlineAsc(eq(myCompany.getId()),
                    states.capture())).thenReturn(List.of(ticket));

            List<MaintenanceTicketResponse> listed = service.list(Set.of(MaintenanceTicketState.CLOSED));

            assertThat(states.getValue()).containsExactly(MaintenanceTicketState.CLOSED);
            assertThat(listed).singleElement().satisfies(closed -> {
                assertThat(closed.closedAt()).isEqualTo(NOW.minusSeconds(30));
                assertThat(closed.slaMet()).isFalse();
                assertThat(closed.outcome()).isEqualTo(MaintenanceOutcome.REPAIRED);
                assertThat(closed.vehicleState()).isEqualTo(VehicleState.AVAILABLE);
                assertThat(closed.overdue()).isFalse(); // a closed ticket is never overdue: its result is slaMet
            });
        }
    }

    private static MaintenanceTicketStateRequest close(MaintenanceOutcome outcome) {
        return new MaintenanceTicketStateRequest(MaintenanceTicketState.CLOSED, outcome);
    }

    private static MaintenanceTicketStateRequest move(MaintenanceTicketState state) {
        return new MaintenanceTicketStateRequest(state, null);
    }

    private void assertUnchanged(MaintenanceTicket ticket, MaintenanceTicketState ticketState, Vehicle vehicle,
            VehicleState vehicleState) {
        assertThat(ticket.getStatus().getStatus()).isEqualTo(ticketState);
        assertThat(vehicle.getStatus().getStatus()).isEqualTo(vehicleState);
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

    /** A ticket the repository finds (and locks) by id, and lists among the vehicle's tickets. */
    private MaintenanceTicket ticketOf(Vehicle vehicle, MaintenanceTicketState state, Instant deadline) {
        MaintenanceTicket ticket = new MaintenanceTicket();
        ReflectionTestUtils.setField(ticket, "id", UUID.randomUUID());
        ticket.setVehicle(vehicle);
        ticket.setCompany(vehicle.getCompany());
        ticket.setTitle("Flat tyre");
        ticket.setPriority(MaintenancePriority.HIGH);
        ticket.setOpenedAt(deadline.minusSeconds(4 * 3600L));
        ticket.setSlaDeadline(deadline);
        ticket.setStatus(seededTicketStatuses.get(state));
        lenient().when(tickets.findByIdForUpdate(ticket.getId())).thenReturn(Optional.of(ticket));
        lenient().when(tickets.findOwnerById(ticket.getId()))
                .thenReturn(Optional.of(new MaintenanceTicketOwner(vehicle.getId(), vehicle.getCompany().getId())));
        ticketsByVehicle.computeIfAbsent(vehicle.getId(), id -> new ArrayList<>()).add(ticket);
        return ticket;
    }

    private static Company company() {
        Company company = new Company();
        ReflectionTestUtils.setField(company, "id", UUID.randomUUID());
        company.setName("Synthetic Company");
        return company;
    }
}
