package ua.tqs.joyride.service.operator;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.entity.BaseEntity;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.tourist.TripSearchService;

/**
 * The rules every operation on a company's trips shares (SCRUM-54, SCRUM-55): only operators, only their own
 * company's trips and hubs (BR3), only scheduled trips change, and a valid schedule.
 */
final class TripAccess {

    private TripAccess() {
    }

    static UUID operatorCompanyId(CurrentUserProvider currentUser) {
        CurrentUser user = currentUser.currentUser();
        if (user.companyId() == null) {
            throw new ForbiddenException("Only operators can manage trips.");
        }
        return user.companyId();
    }

    /** BR3: the trip must exist and belong to the operator's company. */
    static Trip findOwnTrip(TripRepository trips, UUID id, UUID companyId) {
        return own(trips.findById(id), id, companyId);
    }

    /**
     * The company's trip, locked until the end of the transaction ({@code SELECT ... FOR UPDATE}): two changes of the
     * trip, or a change and a booking (BookingService locks it too), happen one after the other.
     */
    static Trip findOwnTripForUpdate(TripRepository trips, UUID id, UUID companyId) {
        return own(trips.findByIdForUpdate(id), id, companyId);
    }

    private static Trip own(Optional<Trip> found, UUID id, UUID companyId) {
        Trip trip = found.orElseThrow(() -> new ResourceNotFoundException("Trip " + id + " not found."));
        if (!trip.getCompany().getId().equals(companyId)) {
            throw new ForbiddenException("The trip belongs to another company.");
        }
        return trip;
    }

    /** BR3: the departure hub must exist and belong to the operator's company. */
    static Hub findOwnHub(HubRepository hubs, UUID id, UUID companyId) {
        Hub hub = hubs.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Hub " + id + " not found."));
        if (!hub.getCompany().getId().equals(companyId)) {
            throw new ForbiddenException("The hub belongs to another company.");
        }
        return hub;
    }

    /** SCRUM-55 AC10: a trip that started, ended or was cancelled stays as it is. */
    static void ensureScheduled(Trip trip, String action) {
        if (trip.getStatus().getStatus() != TripState.SCHEDULED) {
            throw new BusinessRuleException("Only scheduled trips can be " + action + "; this one is "
                    + trip.getStatus().getStatus().name().toLowerCase().replace('_', ' ') + ".");
        }
    }

    /** The trip ends after it starts. */
    static void ensureEndAfterStart(Instant start, Instant end) {
        if (!end.isAfter(start)) {
            throw new BusinessRuleException("The scheduled end must be after the scheduled start.");
        }
    }

    /** A new start is not in the past. */
    static void ensureNotInThePast(Instant start, Instant now) {
        if (start.isBefore(now)) {
            throw new BusinessRuleException("The scheduled start must not be in the past.");
        }
    }

    /**
     * SCRUM-70: the trip lasts within the company's minimum and maximum (AC8) and fits one opening of its departure
     * hub (AC9).
     */
    static void ensureFitsRulesOfUse(Instant start, Instant end, Hub hub, RulesOfUse rules) {
        TripScheduleRules.durationProblem(start, end, rules)
                .or(() -> TripScheduleRules.openingHoursProblem(start, end, hub.getOpeningHours(),
                        hub.getClosingHours()))
                .ifPresent(problem -> {
                    throw new BusinessRuleException(problem);
                });
    }

    static CompanyTripResponse toResponse(Trip trip) {
        Hub hub = trip.getHub();
        return new CompanyTripResponse(trip.getId(), trip.getTitle(), hub.getId(), hub.getName(),
                TripRoute.fromJson(trip.getRoute()), trip.getScheduledStart(), trip.getScheduledEnd(),
                Duration.between(trip.getScheduledStart(), trip.getScheduledEnd()).toMinutes(), trip.getCapacity(),
                trip.getPrice(), trip.getStatus().getStatus(), trip.getActualStart(), trip.getActualEnd(),
                idOf(trip.getVehicle()), codeOf(trip.getVehicle()),
                idOf(trip.getDriver()), nameOf(trip.getDriver()), TripSearchService.isOfferedToTourists(trip));
    }

    private static String codeOf(Vehicle vehicle) {
        return vehicle == null ? null : vehicle.getCode();
    }

    private static String nameOf(Driver driver) {
        return driver == null ? null : driver.getFname() + " " + driver.getLname();
    }

    private static UUID idOf(BaseEntity entity) {
        return entity == null ? null : entity.getId();
    }
}
