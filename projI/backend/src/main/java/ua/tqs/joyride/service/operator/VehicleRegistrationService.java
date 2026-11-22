package ua.tqs.joyride.service.operator;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.VehicleRequest;
import ua.tqs.joyride.dto.operator.VehicleResponse;
import ua.tqs.joyride.dto.operator.VehicleUpdateRequest;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleType;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.DuplicateResourceException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * Registering and editing the vehicles of the operator's company (SCRUM-52). A new vehicle starts INACTIVE, with a
 * code unique on the platform ignoring case, at a hub with room for it (BR4). Edits never touch the code, the state
 * or the telemetry; a reserved or in-use vehicle keeps its hub, type, energy type and licence category; a retired
 * vehicle is final; and the scheduled trips of the vehicle must still fit it (seats and the driver's licence).
 * BR3: an operator only uses their own company's hubs and vehicles.
 */
@Service
@Transactional
public class VehicleRegistrationService {

    /** The states in which a vehicle's hub, type, energy type and licence category are locked (AC8). */
    private static final Set<VehicleState> LOCKED_STATES = Set.of(VehicleState.RESERVED, VehicleState.IN_USE);

    private final VehicleRepository vehicles;
    private final HubRepository hubs;
    private final VehicleTypeRepository types;
    private final VehicleStatusRepository statuses;
    private final TripRepository trips;
    private final HubService hubService;
    private final CurrentUserProvider currentUser;

    @SuppressWarnings("java:S107") // the repositories of the tables a vehicle links to, plus the hub rules
    public VehicleRegistrationService(VehicleRepository vehicles, HubRepository hubs, VehicleTypeRepository types,
            VehicleStatusRepository statuses, TripRepository trips, HubService hubService,
            CurrentUserProvider currentUser) {
        this.vehicles = vehicles;
        this.hubs = hubs;
        this.types = types;
        this.statuses = statuses;
        this.trips = trips;
        this.hubService = hubService;
        this.currentUser = currentUser;
    }

    public VehicleResponse register(VehicleRequest request) {
        UUID companyId = operatorCompanyId();
        Hub hub = findOwnHub(request.hubId(), companyId);
        String code = request.code().strip();
        if (vehicles.existsByCodeIgnoreCase(code)) {
            throw new DuplicateResourceException("The code " + code + " is already in use.");
        }
        hubService.ensureRoomForAnotherVehicle(hub);

        Vehicle vehicle = new Vehicle();
        vehicle.setCode(code);
        vehicle.setCompany(hub.getCompany());
        vehicle.setStatus(statuses.findByStatus(VehicleState.INACTIVE).orElseThrow());
        vehicle.setHub(hub);
        vehicle.setType(type(request.type()));
        vehicle.setEnergyType(request.energyType());
        vehicle.setLicenceCategory(request.licenceCategory());
        vehicle.setSeatCapacity(request.seatCapacity());
        vehicle.setDescription(request.description());
        return VehicleResponse.from(vehicles.save(vehicle));
    }

    public VehicleResponse update(UUID id, VehicleUpdateRequest request) {
        UUID companyId = operatorCompanyId();
        Vehicle vehicle = findOwnVehicle(id, companyId);
        VehicleState state = vehicle.getStatus().getStatus();
        if (state == VehicleState.RETIRED) {
            throw new BusinessRuleException("A retired vehicle can't be edited.");
        }
        Hub hub = findOwnHub(request.hubId(), companyId);
        boolean moves = vehicle.getHub() == null || !vehicle.getHub().getId().equals(hub.getId());
        if (LOCKED_STATES.contains(state) && (moves || changesLockedFields(vehicle, request))) {
            throw new BusinessRuleException("The vehicle is reserved or in use, so its hub, type, energy type and "
                    + "licence category can't be changed.");
        }
        if (moves) {
            hubService.ensureRoomForAnotherVehicle(hub);
        }
        ensureScheduledTripsStillFit(vehicle, request);

        vehicle.setHub(hub);
        vehicle.setType(type(request.type()));
        vehicle.setEnergyType(request.energyType());
        vehicle.setLicenceCategory(request.licenceCategory());
        vehicle.setSeatCapacity(request.seatCapacity());
        vehicle.setDescription(request.description());
        return VehicleResponse.from(vehicle);
    }

    /** AC8: the type, energy type or licence category differ from the vehicle's (the hub is checked apart). */
    private static boolean changesLockedFields(Vehicle vehicle, VehicleUpdateRequest request) {
        VehicleCategory currentType = vehicle.getType() == null ? null : vehicle.getType().getType();
        return currentType != request.type()
                || vehicle.getEnergyType() != request.energyType()
                || vehicle.getLicenceCategory() != request.licenceCategory();
    }

    /**
     * AC9: fewer seats must still hold every scheduled trip of the vehicle. AC13: another licence category must be
     * one every driver of those trips has. Trips are only read when the seats go down or the licence changes.
     */
    private void ensureScheduledTripsStillFit(Vehicle vehicle, VehicleUpdateRequest request) {
        boolean fewerSeats = vehicle.getSeatCapacity() == null || request.seatCapacity() < vehicle.getSeatCapacity();
        boolean otherLicence = vehicle.getLicenceCategory() != request.licenceCategory();
        if (!fewerSeats && !otherLicence) {
            return;
        }
        List<Trip> scheduled = trips.findByVehicleIdAndStatusStatus(vehicle.getId(), TripState.SCHEDULED);
        int largestTrip = scheduled.stream()
                .map(Trip::getCapacity)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .max()
                .orElse(0);
        if (request.seatCapacity() < largestTrip) {
            throw new BusinessRuleException(("The vehicle is assigned to a scheduled trip with a capacity of %d, "
                    + "so it needs at least %d seats.").formatted(largestTrip, largestTrip));
        }
        if (otherLicence && scheduled.stream().map(Trip::getDriver).filter(Objects::nonNull)
                .anyMatch(driver -> !hasLicence(driver, request.licenceCategory()))) {
            throw new BusinessRuleException("The driver assigned to a scheduled trip with this vehicle doesn't have "
                    + "a " + request.licenceCategory() + " licence.");
        }
    }

    private static boolean hasLicence(Driver driver, LicenceCategory category) {
        return category.name().equals(driver.getLicenceCategory());
    }

    private VehicleType type(VehicleCategory category) {
        return types.findByType(category).orElseThrow();
    }

    private UUID operatorCompanyId() {
        CurrentUser user = currentUser.currentUser();
        if (user.companyId() == null) {
            throw new ForbiddenException("Only operators can manage vehicles.");
        }
        return user.companyId();
    }

    /** BR3: the hub must exist and belong to the operator's company. */
    private Hub findOwnHub(UUID id, UUID companyId) {
        Hub hub = hubs.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Hub " + id + " not found."));
        if (!hub.getCompany().getId().equals(companyId)) {
            throw new ForbiddenException("The hub belongs to another company.");
        }
        return hub;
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
