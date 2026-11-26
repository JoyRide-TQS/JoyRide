package ua.tqs.joyride.service.operator;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.dto.operator.DriverResponse;
import ua.tqs.joyride.dto.operator.TripAssignmentRequest;
import ua.tqs.joyride.dto.operator.VehicleResponse;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * Assigning a vehicle and a driver to a trip of the operator's company (SCRUM-56), and the options to choose from.
 * <ul>
 * <li>Only the company's own trips, vehicles and drivers (AC11, BR3), and only SCHEDULED trips (AC10).</li>
 * <li>The vehicle and the driver must meet {@link TripAssignmentRules} (AC2 to AC7) and have no other SCHEDULED or
 * IN_PROGRESS trip that overlaps this one (AC2, AC8). A RESERVED vehicle can take a trip that doesn't overlap.</li>
 * <li>One can be assigned or replaced at a time; the other one stays (AC9). The vehicle becomes RESERVED, and a
 * replaced vehicle is released ({@link VehicleReservations}).</li>
 * </ul>
 * The trip, the vehicle and the driver are locked, in that order, while they are checked: two assignments of the same
 * vehicle or driver then run one after the other and never end up on overlapping trips.
 */
@Service
@Transactional
public class TripAssignmentService {

    private final TripRepository trips;
    private final VehicleRepository vehicles;
    private final DriverRepository drivers;
    private final VehicleReservations reservations;
    private final CurrentUserProvider currentUser;
    private final Clock clock;
    private final RulesOfUseLookup rules;

    @SuppressWarnings("java:S107") // the repositories, the reservations, the user, the clock and the companies' rules
    public TripAssignmentService(TripRepository trips, VehicleRepository vehicles, DriverRepository drivers,
            VehicleReservations reservations, CurrentUserProvider currentUser, Clock clock, RulesOfUseLookup rules) {
        this.trips = trips;
        this.vehicles = vehicles;
        this.drivers = drivers;
        this.reservations = reservations;
        this.currentUser = currentUser;
        this.clock = clock;
        this.rules = rules;
    }

    public CompanyTripResponse assign(UUID tripId, TripAssignmentRequest request) {
        UUID companyId = TripAccess.operatorCompanyId(currentUser);
        Trip trip = ownTrip(trips.findByIdForUpdate(tripId), tripId, companyId);
        TripAccess.ensureScheduled(trip, "assigned");
        boolean newVehicle = request.vehicleId() != null;
        boolean newDriver = request.driverId() != null;
        Vehicle vehicle = newVehicle
                ? ownVehicle(vehicles.findByIdForUpdate(request.vehicleId()), request.vehicleId(), companyId)
                : trip.getVehicle();
        Driver driver = newDriver
                ? ownDriver(drivers.findByIdForUpdate(request.driverId()), request.driverId(), companyId)
                : trip.getDriver();

        RulesOfUse companyRules = rules.rulesOf(companyId);
        if (newVehicle) {
            refuseIfPresent(vehicleProblem(vehicle, trip, companyRules));
        }
        if (newDriver) {
            refuseIfPresent(driverProblem(driver, trip, companyRules));
        }
        if (vehicle != null && driver != null) {
            refuseIfPresent(TripAssignmentRules.licenceProblem(driver, vehicle));
        }

        if (newVehicle) {
            Vehicle previous = trip.getVehicle();
            trip.setVehicle(vehicle);
            if (previous != null && !previous.getId().equals(vehicle.getId())) {
                reservations.release(previous, trip.getId());
            }
            reservations.reserve(vehicle);
        }
        trip.setDriver(driver);
        return TripAccess.toResponse(trip);
    }

    /** The company's vehicles at the trip's departure hub that fit it, and that the driver can drive. */
    @Transactional(readOnly = true)
    public List<VehicleResponse> assignableVehicles(UUID tripId, UUID driverId) {
        UUID companyId = TripAccess.operatorCompanyId(currentUser);
        Trip trip = scheduledOwnTrip(tripId, companyId);
        Driver driver = driverId == null
                ? trip.getDriver()
                : ownDriver(drivers.findById(driverId), driverId, companyId);
        RulesOfUse companyRules = rules.rulesOf(companyId);
        return vehicles.findByHubIdOrderByCodeAsc(trip.getHub().getId()).stream()
                .filter(vehicle -> companyId.equals(vehicle.getCompany().getId()))
                .filter(vehicle -> vehicleProblem(vehicle, trip, companyRules).isEmpty())
                .filter(vehicle -> driver == null || TripAssignmentRules.licenceProblem(driver, vehicle).isEmpty())
                .map(VehicleResponse::from)
                .toList();
    }

    /** The company's drivers that fit the trip, and that can drive the vehicle. */
    @Transactional(readOnly = true)
    public List<DriverResponse> assignableDrivers(UUID tripId, UUID vehicleId) {
        UUID companyId = TripAccess.operatorCompanyId(currentUser);
        Trip trip = scheduledOwnTrip(tripId, companyId);
        Vehicle vehicle = vehicleId == null
                ? trip.getVehicle()
                : ownVehicle(vehicles.findById(vehicleId), vehicleId, companyId);
        LocalDate today = LocalDate.now(clock);
        RulesOfUse companyRules = rules.rulesOf(companyId);
        return drivers.findByCompanyIdOrderByLnameAscFnameAsc(companyId).stream()
                .filter(driver -> driverProblem(driver, trip, companyRules).isEmpty())
                .filter(driver -> vehicle == null || TripAssignmentRules.licenceProblem(driver, vehicle).isEmpty())
                .map(driver -> DriverResponse.from(driver, today))
                .toList();
    }

    // ---------------------------------------------------------------------------------------------------------------

    /**
     * AC2 to AC5 with the company's minimum energy level (BR7), then AC2: no other trip of the vehicle overlaps this
     * one or comes within the company's turnaround gap of it (BR8, SCRUM-70).
     */
    private Optional<String> vehicleProblem(Vehicle vehicle, Trip trip, RulesOfUse companyRules) {
        Duration gap = companyRules.turnaroundGap();
        return TripAssignmentRules.vehicleProblem(vehicle, trip, companyRules.minEnergyLevel())
                .or(() -> trips.findClashesOfVehicle(vehicle.getId(), trip.getId(),
                        trip.getScheduledStart().minus(gap), trip.getScheduledEnd().plus(gap)).stream().findFirst()
                        .map(clash -> clashProblem("vehicle", vehicle.getCode(), trip, clash, gap)));
    }

    /** AC7, then AC8: no other trip of the driver overlaps this one or comes within the turnaround gap (BR8). */
    private Optional<String> driverProblem(Driver driver, Trip trip, RulesOfUse companyRules) {
        Duration gap = companyRules.turnaroundGap();
        return TripAssignmentRules.expiryProblem(driver, trip)
                .or(() -> trips.findClashesOfDriver(driver.getId(), trip.getId(),
                        trip.getScheduledStart().minus(gap), trip.getScheduledEnd().plus(gap)).stream().findFirst()
                        .map(clash -> clashProblem("driver", driver.getFname() + " " + driver.getLname(), trip,
                                clash, gap)));
    }

    /** Why the vehicle or driver is not free: on an overlapping trip, or on one too close to this one (BR8). */
    private static String clashProblem(String what, String who, Trip trip, Trip clash, Duration gap) {
        boolean overlaps = clash.getScheduledStart().isBefore(trip.getScheduledEnd())
                && clash.getScheduledEnd().isAfter(trip.getScheduledStart());
        if (overlaps) {
            return "The %s is already assigned to an overlapping trip: %s is on \"%s\".".formatted(what, who,
                    clash.getTitle());
        }
        return "The %s needs %s between trips: %s is on \"%s\", too close to this one.".formatted(what,
                TripScheduleRules.format(gap), who, clash.getTitle());
    }

    private static void refuseIfPresent(Optional<String> problem) {
        if (problem.isPresent()) {
            throw new BusinessRuleException(problem.get());
        }
    }

    private Trip scheduledOwnTrip(UUID tripId, UUID companyId) {
        Trip trip = ownTrip(trips.findById(tripId), tripId, companyId);
        TripAccess.ensureScheduled(trip, "assigned");
        return trip;
    }

    /** BR3: the trip must exist and belong to the operator's company. */
    private static Trip ownTrip(Optional<Trip> found, UUID id, UUID companyId) {
        Trip trip = found.orElseThrow(() -> new ResourceNotFoundException("Trip " + id + " not found."));
        if (!trip.getCompany().getId().equals(companyId)) {
            throw new ForbiddenException("The trip belongs to another company.");
        }
        return trip;
    }

    /** BR3: the vehicle must exist and belong to the operator's company. */
    private static Vehicle ownVehicle(Optional<Vehicle> found, UUID id, UUID companyId) {
        Vehicle vehicle = found.orElseThrow(() -> new ResourceNotFoundException("Vehicle " + id + " not found."));
        if (!vehicle.getCompany().getId().equals(companyId)) {
            throw new ForbiddenException("The vehicle belongs to another company.");
        }
        return vehicle;
    }

    /** BR3: the driver must exist and belong to the operator's company. */
    private static Driver ownDriver(Optional<Driver> found, UUID id, UUID companyId) {
        Driver driver = found.orElseThrow(() -> new ResourceNotFoundException("Driver " + id + " not found."));
        if (!driver.getCompany().getId().equals(companyId)) {
            throw new ForbiddenException("The driver belongs to another company.");
        }
        return driver;
    }
}
