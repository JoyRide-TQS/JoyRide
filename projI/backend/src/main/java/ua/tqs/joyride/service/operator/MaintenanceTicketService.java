package ua.tqs.joyride.service.operator;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.MaintenanceTicketRequest;
import ua.tqs.joyride.dto.operator.MaintenanceTicketResponse;
import ua.tqs.joyride.dto.operator.MaintenanceTicketStateRequest;
import ua.tqs.joyride.entity.operator.MaintenanceOutcome;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.operator.MaintenanceTicketOwner;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * Maintenance tickets of the operator's company. Opening one is the only way a vehicle goes into maintenance
 * (SCRUM-66): the ticket is OPEN with an SLA deadline that follows its priority (BR29), and the vehicle becomes
 * UNDER_MAINTENANCE (BR5) and leaves its scheduled trips, which keep their driver (as in SCRUM-56) until the operator
 * assigns them another vehicle. The ticket then follows its lifecycle ({@link MaintenanceTicketLifecycle}, SCRUM-67);
 * closing or cancelling the vehicle's last open ticket is the only way out of maintenance (BR30).
 */
@Service
@Transactional
public class MaintenanceTicketService {

    /** A ticket is open until it is closed or cancelled. */
    private static final Set<MaintenanceTicketState> OPEN_STATES = EnumSet.of(
            MaintenanceTicketState.OPEN, MaintenanceTicketState.ASSIGNED, MaintenanceTicketState.IN_PROGRESS);

    /** The states a vehicle may be in to get a ticket (AC1, AC3, AC5). */
    private static final Set<VehicleState> TICKET_STATES = EnumSet.of(
            VehicleState.AVAILABLE, VehicleState.RESERVED, VehicleState.UNDER_MAINTENANCE);

    private final MaintenanceTicketRepository tickets;
    private final MaintenanceTicketStatusRepository ticketStatuses;
    private final VehicleRepository vehicles;
    private final VehicleStatusRepository vehicleStatuses;
    private final OutOfServiceTrips outOfServiceTrips;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    @SuppressWarnings("java:S107") // the repositories of the tables a ticket touches, the current user and the clock
    public MaintenanceTicketService(MaintenanceTicketRepository tickets,
            MaintenanceTicketStatusRepository ticketStatuses, VehicleRepository vehicles,
            VehicleStatusRepository vehicleStatuses, OutOfServiceTrips outOfServiceTrips,
            CurrentUserProvider currentUser, Clock clock) {
        this.tickets = tickets;
        this.ticketStatuses = ticketStatuses;
        this.vehicles = vehicles;
        this.vehicleStatuses = vehicleStatuses;
        this.outOfServiceTrips = outOfServiceTrips;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * The vehicle's scheduled trips are locked, then the vehicle, in the order of a trip assignment, so the two never
     * deadlock; the trips that lose the vehicle tell their tourists (OutOfServiceTrips, SCRUM-56).
     */
    public MaintenanceTicketResponse open(MaintenanceTicketRequest request) {
        UUID companyId = operatorCompanyId();
        outOfServiceTrips.lock(request.vehicleId());
        Vehicle vehicle = findOwnVehicleForUpdate(request.vehicleId(), companyId);
        VehicleState state = vehicle.getStatus().getStatus();
        if (!TICKET_STATES.contains(state)) {
            throw new BusinessRuleException("Only an available, reserved or under-maintenance vehicle can get a "
                    + "maintenance ticket; this vehicle is " + state + ".");
        }
        if (state != VehicleState.UNDER_MAINTENANCE) {
            vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.UNDER_MAINTENANCE).orElseThrow());
            outOfServiceTrips.takeOff(vehicle);
        }

        Instant now = clock.instant();
        MaintenanceTicket ticket = new MaintenanceTicket();
        ticket.setVehicle(vehicle);
        ticket.setCompany(vehicle.getCompany());
        ticket.setTitle(request.title().trim());
        ticket.setDescription(request.description());
        ticket.setPriority(request.priority());
        ticket.setOpenedAt(now);
        ticket.setSlaDeadline(MaintenanceSla.deadline(now, request.priority()));
        ticket.setStatus(ticketStatuses.findByStatus(MaintenanceTicketState.OPEN).orElseThrow());
        return MaintenanceTicketResponse.from(tickets.save(ticket), now);
    }

    /**
     * Moves the ticket through its lifecycle (SCRUM-67). Closing records the time and whether the SLA was met (BR30):
     * a repaired vehicle becomes AVAILABLE once it has no other open ticket, and one that can't be repaired is retired,
     * with its other open tickets closed too (agreed with the PO). Cancelling frees the vehicle like closing it as
     * repaired.
     * <p>
     * The vehicle is locked first, then the ticket, until the end of the transaction. Every change to a ticket thus
     * holds its vehicle's lock before it touches any ticket, and so does opening one, so closing a ticket as not
     * repairable can write to the vehicle's other open tickets without deadlocking with a change to one of them, and
     * a ticket opened at the same time is always seen.
     */
    public MaintenanceTicketResponse changeState(UUID id, MaintenanceTicketStateRequest request) {
        UUID companyId = operatorCompanyId();
        MaintenanceTicketOwner owner = tickets.findOwnerById(id)
                .orElseThrow(() -> ticketNotFound(id));
        if (!owner.companyId().equals(companyId)) {
            throw new ForbiddenException("The maintenance ticket belongs to another company.");
        }
        Vehicle vehicle = vehicles.findByIdForUpdate(owner.vehicleId()).orElseThrow();
        MaintenanceTicket ticket = tickets.findByIdForUpdate(id).orElseThrow(() -> ticketNotFound(id));
        MaintenanceTicketState target = request.state();
        MaintenanceTicketLifecycle.ensureCanChange(ticket.getStatus().getStatus(), target);
        if (target == MaintenanceTicketState.CLOSED && request.outcome() == null) {
            throw new BusinessRuleException("Say whether the vehicle was repaired to close the ticket.");
        }

        Instant now = clock.instant();
        switch (target) {
            case CLOSED -> {
                close(ticket, request.outcome(), now);
                if (request.outcome() == MaintenanceOutcome.NOT_REPAIRABLE) {
                    retire(vehicle, ticket, now);
                } else {
                    releaseIfNoOtherOpenTicket(vehicle, ticket);
                }
            }
            case CANCELLED -> {
                ticket.setStatus(ticketStatuses.findByStatus(MaintenanceTicketState.CANCELLED).orElseThrow());
                releaseIfNoOtherOpenTicket(vehicle, ticket);
            }
            default -> ticket.setStatus(ticketStatuses.findByStatus(target).orElseThrow());
        }
        return MaintenanceTicketResponse.from(ticket, now);
    }

    /** The company's tickets in these states, the most urgent first; the open ones when no state is given. */
    @Transactional(readOnly = true)
    public List<MaintenanceTicketResponse> list(Set<MaintenanceTicketState> states) {
        UUID companyId = operatorCompanyId();
        Set<MaintenanceTicketState> wanted = states == null || states.isEmpty() ? OPEN_STATES : states;
        Instant now = clock.instant();
        return tickets.findByCompanyIdAndStatusStatusInOrderBySlaDeadlineAsc(companyId, wanted).stream()
                .map(ticket -> MaintenanceTicketResponse.from(ticket, now))
                .toList();
    }

    private void close(MaintenanceTicket ticket, MaintenanceOutcome outcome, Instant now) {
        ticket.setStatus(ticketStatuses.findByStatus(MaintenanceTicketState.CLOSED).orElseThrow());
        ticket.setClosedAt(now);
        ticket.setSlaMet(MaintenanceSla.isMet(ticket.getSlaDeadline(), now));
        ticket.setOutcome(outcome);
    }

    /** BR30: the vehicle leaves maintenance, AVAILABLE, only when it has no other open ticket. */
    private void releaseIfNoOtherOpenTicket(Vehicle vehicle, MaintenanceTicket ticket) {
        if (vehicle.getStatus().getStatus() == VehicleState.UNDER_MAINTENANCE
                && otherOpenTickets(vehicle, ticket).isEmpty()) {
            vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.AVAILABLE).orElseThrow());
        }
    }

    /** AC5: a vehicle that can't be repaired is retired for good; its other open tickets are closed too. */
    private void retire(Vehicle vehicle, MaintenanceTicket ticket, Instant now) {
        for (MaintenanceTicket other : otherOpenTickets(vehicle, ticket)) {
            close(other, MaintenanceOutcome.NOT_REPAIRABLE, now);
        }
        vehicle.setRepairable(false);
        vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.RETIRED).orElseThrow());
    }

    private List<MaintenanceTicket> otherOpenTickets(Vehicle vehicle, MaintenanceTicket ticket) {
        return tickets.findByVehicleIdAndStatusStatusIn(vehicle.getId(), OPEN_STATES).stream()
                .filter(other -> !other.getId().equals(ticket.getId()))
                .toList();
    }

    private static ResourceNotFoundException ticketNotFound(UUID id) {
        return new ResourceNotFoundException("Maintenance ticket " + id + " not found.");
    }

    private UUID operatorCompanyId() {
        CurrentUser user = currentUser.currentUser();
        if (user.companyId() == null) {
            throw new ForbiddenException("Only operators can manage maintenance tickets.");
        }
        return user.companyId();
    }

    /**
     * BR3: the vehicle must exist and belong to the operator's company. It stays locked until the end of the
     * transaction, so a trip assignment can't take it while it goes into maintenance.
     */
    private Vehicle findOwnVehicleForUpdate(UUID id, UUID companyId) {
        Vehicle vehicle = vehicles.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle " + id + " not found."));
        if (!vehicle.getCompany().getId().equals(companyId)) {
            throw new ForbiddenException("The vehicle belongs to another company.");
        }
        return vehicle;
    }
}
