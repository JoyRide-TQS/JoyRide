package ua.tqs.joyride.service.operator;

import static ua.tqs.joyride.entity.operator.VehicleState.AVAILABLE;
import static ua.tqs.joyride.entity.operator.VehicleState.INACTIVE;
import static ua.tqs.joyride.entity.operator.VehicleState.IN_USE;
import static ua.tqs.joyride.entity.operator.VehicleState.RESERVED;
import static ua.tqs.joyride.entity.operator.VehicleState.RETIRED;
import static ua.tqs.joyride.entity.operator.VehicleState.UNDER_MAINTENANCE;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.VehicleResponse;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * The fleet of the operator's company and the state changes an operator makes by hand (SCRUM-51), following
 * the vehicle lifecycle (BR5). Bookings, trips, rentals and maintenance tickets make the other transitions of
 * the lifecycle in their own services: only opening a ticket puts a vehicle into maintenance (SCRUM-66), and only
 * closing or cancelling its tickets takes it out (SCRUM-67). BR3: an operator only sees and changes their own company's vehicles.
 */
@Service
@Transactional
public class VehicleService {

    /** For each state an operator may set by hand, the states the vehicle may come from. */
    private static final Map<VehicleState, Set<VehicleState>> MANUAL_TRANSITIONS = Map.of(
            AVAILABLE, Set.of(INACTIVE),
            INACTIVE, Set.of(AVAILABLE),
            RETIRED, Set.of(INACTIVE));

    /** Why a vehicle can't get each state from any other state; {@code %s} is its current state. */
    private static final Map<VehicleState, String> REFUSALS = Map.of(
            AVAILABLE, "Only an inactive vehicle can be activated; this vehicle is %s.",
            INACTIVE, "Only an available vehicle can be deactivated; this vehicle is %s.",
            RETIRED, "Only an inactive vehicle can be retired; this vehicle is %s.");

    /**
     * The states an operator sets by hand that take a vehicle out of service: its scheduled trips lose it (SCRUM-56),
     * so it is RESERVED only while it has trips, and the operator assigns those trips another vehicle. A maintenance
     * ticket does the same (SCRUM-66, MaintenanceTicketService).
     */
    private static final Set<VehicleState> OUT_OF_SERVICE = Set.of(INACTIVE, RETIRED);

    private final VehicleRepository vehicles;
    private final VehicleStatusRepository statuses;
    private final CurrentUserProvider currentUser;
    private final TripRepository trips;

    public VehicleService(VehicleRepository vehicles, VehicleStatusRepository statuses,
            CurrentUserProvider currentUser, TripRepository trips) {
        this.vehicles = vehicles;
        this.statuses = statuses;
        this.currentUser = currentUser;
        this.trips = trips;
    }

    @Transactional(readOnly = true)
    public List<VehicleResponse> listVehicles() {
        return vehicles.findByCompanyIdOrderByCodeAsc(operatorCompanyId()).stream()
                .map(VehicleResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public VehicleResponse getVehicle(UUID id) {
        return VehicleResponse.from(findOwnVehicle(id, operatorCompanyId()));
    }

    public VehicleResponse changeState(UUID id, VehicleState target) {
        Vehicle vehicle = findOwnVehicle(id, operatorCompanyId());
        ensureOperatorMayChange(vehicle.getStatus().getStatus(), target);
        vehicle.setStatus(statuses.findByStatus(target).orElseThrow());
        if (OUT_OF_SERVICE.contains(target)) {
            takeOffItsScheduledTrips(vehicle);
        }
        return VehicleResponse.from(vehicle);
    }

    /**
     * SCRUM-56: a vehicle out of service no longer runs its scheduled trips. They keep their driver and wait for another
     * vehicle; meanwhile tourists don't see them (SCRUM-54 AC9).
     */
    private void takeOffItsScheduledTrips(Vehicle vehicle) {
        for (Trip trip : trips.findByVehicleIdAndStatusStatus(vehicle.getId(), TripState.SCHEDULED)) {
            trip.setVehicle(null);
        }
    }

    /** The rules, in the order the product owner set: retired, in use, system states, then the lifecycle. */
    private void ensureOperatorMayChange(VehicleState current, VehicleState target) {
        if (current == RETIRED) {
            throw new BusinessRuleException("A retired vehicle can't change state.");
        }
        if (current == IN_USE) {
            throw new BusinessRuleException(
                    "The vehicle is in use, so its state can't be changed until the use ends.");
        }
        if (target == RESERVED || target == IN_USE) {
            throw new BusinessRuleException("Only bookings, trips and rentals set the RESERVED and IN_USE states.");
        }
        if (target == UNDER_MAINTENANCE) {
            // SCRUM-66: a vehicle goes into maintenance only with a ticket (MaintenanceTicketService)
            throw new BusinessRuleException("Only opening a maintenance ticket puts a vehicle into maintenance.");
        }
        if (current == UNDER_MAINTENANCE) {
            // SCRUM-67: closing or cancelling its last ticket makes it AVAILABLE, or RETIRED when not repairable
            throw new BusinessRuleException(
                    "A vehicle leaves maintenance only when its maintenance tickets are closed or cancelled.");
        }
        if (current == target) {
            throw new BusinessRuleException("The vehicle is already " + current + ".");
        }
        if (!MANUAL_TRANSITIONS.get(target).contains(current)) {
            throw new BusinessRuleException(REFUSALS.get(target).formatted(current));
        }
    }

    private UUID operatorCompanyId() {
        CurrentUser user = currentUser.currentUser();
        if (user.companyId() == null) {
            throw new ForbiddenException("Only operators can manage vehicles.");
        }
        return user.companyId();
    }

    /** BR3: the vehicle must exist and belong to the operator's company. */
    private Vehicle findOwnVehicle(UUID id, UUID companyId) {
        Vehicle vehicle = vehicles.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle " + id + " not found."));
        if (!vehicle.getCompany().getId().equals(companyId)) {
            throw new ForbiddenException("The vehicle belongs to another company.");
        }
        return vehicle;
    }
}
