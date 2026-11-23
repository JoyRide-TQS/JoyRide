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
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * Maintenance tickets of the operator's company (SCRUM-66). Opening one is the only way a vehicle goes into
 * maintenance: the ticket is OPEN with an SLA deadline that follows its priority (BR29), and the vehicle becomes
 * UNDER_MAINTENANCE (BR5) and leaves its scheduled trips, which keep their driver (as in SCRUM-56) until the operator
 * assigns them another vehicle.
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
    private final TripRepository trips;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    @SuppressWarnings("java:S107") // the repositories of the tables a ticket touches, the current user and the clock
    public MaintenanceTicketService(MaintenanceTicketRepository tickets,
            MaintenanceTicketStatusRepository ticketStatuses, VehicleRepository vehicles,
            VehicleStatusRepository vehicleStatuses, TripRepository trips, CurrentUserProvider currentUser,
            Clock clock) {
        this.tickets = tickets;
        this.ticketStatuses = ticketStatuses;
        this.vehicles = vehicles;
        this.vehicleStatuses = vehicleStatuses;
        this.trips = trips;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    public MaintenanceTicketResponse open(MaintenanceTicketRequest request) {
        UUID companyId = operatorCompanyId();
        Vehicle vehicle = findOwnVehicleForUpdate(request.vehicleId(), companyId);
        VehicleState state = vehicle.getStatus().getStatus();
        if (!TICKET_STATES.contains(state)) {
            throw new BusinessRuleException("Only an available, reserved or under-maintenance vehicle can get a "
                    + "maintenance ticket; this vehicle is " + state + ".");
        }
        if (state != VehicleState.UNDER_MAINTENANCE) {
            vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.UNDER_MAINTENANCE).orElseThrow());
            takeOffItsScheduledTrips(vehicle);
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

    /** A vehicle in maintenance no longer runs its scheduled trips; they keep their driver (SCRUM-56). */
    private void takeOffItsScheduledTrips(Vehicle vehicle) {
        for (Trip trip : trips.findByVehicleIdAndStatusStatus(vehicle.getId(), TripState.SCHEDULED)) {
            trip.setVehicle(null);
        }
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
