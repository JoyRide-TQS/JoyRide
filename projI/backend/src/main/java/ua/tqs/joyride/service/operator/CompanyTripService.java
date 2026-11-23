package ua.tqs.joyride.service.operator;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.dto.operator.TripRequest;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.security.CurrentUserProvider;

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
        return toResponse(TripAccess.findOwnTrip(trips, id, operatorCompanyId()));
    }

    public CompanyTripResponse createTrip(TripRequest request) {
        UUID companyId = operatorCompanyId();
        TripAccess.ensureEndAfterStart(request.scheduledStart(), request.scheduledEnd());
        TripAccess.ensureNotInThePast(request.scheduledStart(), clock.instant());
        Hub hub = TripAccess.findOwnHub(hubs, request.hubId(), companyId);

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
        return TripAccess.operatorCompanyId(currentUser);
    }

    private TripStatus scheduledStatus() {
        return statuses.findByStatus(TripState.SCHEDULED)
                .orElseThrow(() -> new IllegalStateException("The trip status SCHEDULED is missing."));
    }

    private static CompanyTripResponse toResponse(Trip trip) {
        return TripAccess.toResponse(trip);
    }
}
