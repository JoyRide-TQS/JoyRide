package ua.tqs.joyride.service.operator;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.dto.operator.TripRequest;
import ua.tqs.joyride.entity.BaseEntity;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.tourist.TripSearchService;

/**
 * Pre-planned trips of the operator's company (SCRUM-54). A trip leaves from one of the company's hubs (BR3), its
 * scheduled end is after its start and the start is not in the past. A new trip is SCHEDULED, without vehicle or
 * driver, so tourists don't see it until both are assigned.
 */
@Service
@Transactional
public class CompanyTripService {

    private final TripRepository trips;
    private final TripStatusRepository statuses;
    private final HubRepository hubs;
    private final CompanyRepository companies;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    public CompanyTripService(TripRepository trips, TripStatusRepository statuses, HubRepository hubs,
            CompanyRepository companies, CurrentUserProvider currentUser, Clock clock) {
        this.trips = trips;
        this.statuses = statuses;
        this.hubs = hubs;
        this.companies = companies;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CompanyTripResponse> listTrips() {
        return trips.findByCompanyIdOrderByScheduledStartAsc(operatorCompanyId()).stream()
                .map(CompanyTripService::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public CompanyTripResponse getTrip(UUID id) {
        UUID companyId = operatorCompanyId();
        Trip trip = trips.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Trip " + id + " not found."));
        if (!trip.getCompany().getId().equals(companyId)) {
            throw new ForbiddenException("The trip belongs to another company.");
        }
        return toResponse(trip);
    }

    public CompanyTripResponse createTrip(TripRequest request) {
        UUID companyId = operatorCompanyId();
        ensureValidSchedule(request.scheduledStart(), request.scheduledEnd());
        Hub hub = findOwnHub(request.hubId(), companyId);

        Trip trip = new Trip();
        trip.setCompany(companies.getReferenceById(companyId));
        trip.setHub(hub);
        trip.setTitle(request.title().strip());
        trip.setRoute(TripRoute.toJson(request.route()));
        trip.setScheduledStart(request.scheduledStart());
        trip.setScheduledEnd(request.scheduledEnd());
        trip.setCapacity(request.capacity());
        trip.setPrice(request.pricePerSeat());
        trip.setStatus(scheduledStatus());
        return toResponse(trips.save(trip));
    }

    private UUID operatorCompanyId() {
        CurrentUser user = currentUser.currentUser();
        if (user.companyId() == null) {
            throw new ForbiddenException("Only operators can manage trips.");
        }
        return user.companyId();
    }

    /** BR3: the departure hub must exist and belong to the operator's company. */
    private Hub findOwnHub(UUID id, UUID companyId) {
        Hub hub = hubs.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Hub " + id + " not found."));
        if (!hub.getCompany().getId().equals(companyId)) {
            throw new ForbiddenException("The hub belongs to another company.");
        }
        return hub;
    }

    /** AC5: the trip ends after it starts, and it does not start in the past. */
    private void ensureValidSchedule(Instant start, Instant end) {
        if (!end.isAfter(start)) {
            throw new BusinessRuleException("The scheduled end must be after the scheduled start.");
        }
        if (start.isBefore(clock.instant())) {
            throw new BusinessRuleException("The scheduled start must not be in the past.");
        }
    }

    private TripStatus scheduledStatus() {
        return statuses.findByStatus(TripState.SCHEDULED)
                .orElseThrow(() -> new IllegalStateException("The trip status SCHEDULED is missing."));
    }

    private static CompanyTripResponse toResponse(Trip trip) {
        Hub hub = trip.getHub();
        return new CompanyTripResponse(trip.getId(), trip.getTitle(), hub.getId(), hub.getName(),
                TripRoute.fromJson(trip.getRoute()), trip.getScheduledStart(), trip.getScheduledEnd(),
                Duration.between(trip.getScheduledStart(), trip.getScheduledEnd()).toMinutes(), trip.getCapacity(),
                trip.getPrice(), trip.getStatus().getStatus(), idOf(trip.getVehicle()), idOf(trip.getDriver()),
                TripSearchService.isOfferedToTourists(trip));
    }

    private static UUID idOf(BaseEntity entity) {
        return entity == null ? null : entity.getId();
    }
}
