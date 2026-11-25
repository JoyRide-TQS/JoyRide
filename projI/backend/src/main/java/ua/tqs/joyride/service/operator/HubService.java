package ua.tqs.joyride.service.operator;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.HubRequest;
import ua.tqs.joyride.dto.operator.HubResponse;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.DuplicateResourceException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * Hubs of the operator's company (SCRUM-50). Rules: BR3 (an operator only accesses their own company's
 * hubs), BR4 (a hub never stores more vehicles than its maximum) and BR31 (valid opening hours).
 */
@Service
@Transactional
public class HubService {

    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final CompanyRepository companies;
    private final TripRepository trips;
    private final CurrentUserProvider currentUser;

    public HubService(HubRepository hubs, VehicleRepository vehicles, CompanyRepository companies,
            TripRepository trips, CurrentUserProvider currentUser) {
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.companies = companies;
        this.trips = trips;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public List<HubResponse> listHubs() {
        return hubs.findByCompanyIdOrderByNameAsc(operatorCompanyId()).stream()
                .map(HubResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public HubResponse getHub(UUID id) {
        return HubResponse.from(findOwnHub(id, operatorCompanyId()));
    }

    public HubResponse createHub(HubRequest request) {
        UUID companyId = operatorCompanyId();
        ensureValidOpeningHours(request);
        String name = request.name().strip();
        if (hubs.existsByCompanyIdAndNameIgnoreCase(companyId, name)) {
            throw duplicateName(name);
        }
        Hub hub = new Hub();
        hub.setCompany(companies.getReferenceById(companyId));
        apply(request, hub);
        return HubResponse.from(hubs.save(hub));
    }

    public HubResponse updateHub(UUID id, HubRequest request) {
        UUID companyId = operatorCompanyId();
        Hub hub = findOwnHub(id, companyId);
        ensureValidOpeningHours(request);
        String name = request.name().strip();
        if (hubs.existsByCompanyIdAndNameIgnoreCaseAndIdNot(companyId, name, id)) {
            throw duplicateName(name);
        }
        ensureMaximumFitsStoredVehicles(hub, request.maxVehicles());
        apply(request, hub);
        return HubResponse.from(hub, scheduledTripsOutsideHours(hub));
    }

    /**
     * SCRUM-70 AC13: the hub's scheduled trips that its (new) opening hours leave out. They are not changed: the
     * operator is warned and decides.
     */
    private List<HubResponse.TripOutsideHours> scheduledTripsOutsideHours(Hub hub) {
        return trips.findByHubIdAndStatusStatusOrderByScheduledStartAsc(hub.getId(), TripState.SCHEDULED).stream()
                .filter(trip -> TripScheduleRules.openingHoursProblem(trip.getScheduledStart(),
                        trip.getScheduledEnd(), hub.getOpeningHours(), hub.getClosingHours()).isPresent())
                .map(HubResponse.TripOutsideHours::from)
                .toList();
    }

    /**
     * BR4: refuses another vehicle when the hub already stores its maximum. Called when a vehicle is added
     * to a hub (vehicle registration story).
     */
    @Transactional(readOnly = true)
    public void ensureRoomForAnotherVehicle(Hub hub) {
        if (vehicles.countByHubId(hub.getId()) >= hub.getMaxVehicles()) {
            throw new BusinessRuleException("The hub %s is full: it already stores its maximum of %d vehicles."
                    .formatted(hub.getName(), hub.getMaxVehicles()));
        }
    }

    private UUID operatorCompanyId() {
        CurrentUser user = currentUser.currentUser();
        if (user.companyId() == null) {
            throw new ForbiddenException("Only operators can manage hubs.");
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

    /** BR31: the opening time must differ from the closing time; an earlier closing time crosses midnight. */
    private static void ensureValidOpeningHours(HubRequest request) {
        if (request.openingHours().equals(request.closingHours())) {
            throw new BusinessRuleException("The opening time must be different from the closing time.");
        }
    }

    /** BR4: the maximum cannot go below the vehicles the hub already stores. */
    private void ensureMaximumFitsStoredVehicles(Hub hub, int maxVehicles) {
        long stored = vehicles.countByHubId(hub.getId());
        if (maxVehicles < stored) {
            throw new BusinessRuleException(
                    "The hub already stores %d vehicles, so its maximum cannot be lower than %d."
                            .formatted(stored, stored));
        }
    }

    private static DuplicateResourceException duplicateName(String name) {
        return new DuplicateResourceException("A hub named " + name + " already exists in your company.");
    }

    private static void apply(HubRequest request, Hub hub) {
        hub.setName(request.name().strip());
        hub.setAddress(request.address().strip());
        hub.setLatitude(request.latitude());
        hub.setLongitude(request.longitude());
        hub.setMaxVehicles(request.maxVehicles());
        hub.setOpeningHours(request.openingHours());
        hub.setClosingHours(request.closingHours());
    }
}
