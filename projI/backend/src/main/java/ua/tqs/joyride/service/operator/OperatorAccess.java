package ua.tqs.joyride.service.operator;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * Shared operator access and multi-tenant ownership checks (BR3): ensures the caller is an operator assigned to a
 * company and that every loaded hub, vehicle, driver or trip belongs to that company.
 */
final class OperatorAccess {

    private OperatorAccess() {
    }

    static CurrentUser requireOperator(CurrentUserProvider currentUser, String forbiddenMessage) {
        CurrentUser user = currentUser.currentUser();
        if (user.companyId() == null) {
            throw new ForbiddenException(forbiddenMessage);
        }
        return user;
    }

    static UUID companyId(CurrentUserProvider currentUser, String forbiddenMessage) {
        return requireOperator(currentUser, forbiddenMessage).companyId();
    }

    static Hub ownHub(HubRepository hubs, UUID id, UUID companyId) {
        return own(hubs.findById(id), "Hub", id, Hub::getCompany, companyId);
    }

    static Vehicle ownVehicle(VehicleRepository vehicles, UUID id, UUID companyId) {
        return ownVehicle(vehicles.findById(id), id, companyId);
    }

    static Vehicle ownVehicleForUpdate(VehicleRepository vehicles, UUID id, UUID companyId) {
        return ownVehicle(vehicles.findByIdForUpdate(id), id, companyId);
    }

    static Vehicle ownVehicle(Optional<Vehicle> found, UUID id, UUID companyId) {
        return own(found, "Vehicle", id, Vehicle::getCompany, companyId);
    }

    static Driver ownDriver(DriverRepository drivers, UUID id, UUID companyId) {
        return ownDriver(drivers.findById(id), id, companyId);
    }

    static Driver ownDriverForUpdate(DriverRepository drivers, UUID id, UUID companyId) {
        return ownDriver(drivers.findByIdForUpdate(id), id, companyId);
    }

    static Driver ownDriver(Optional<Driver> found, UUID id, UUID companyId) {
        return own(found, "Driver", id, Driver::getCompany, companyId);
    }

    static Trip ownTrip(TripRepository trips, UUID id, UUID companyId) {
        return ownTrip(trips.findById(id), id, companyId);
    }

    static Trip ownTripForUpdate(TripRepository trips, UUID id, UUID companyId) {
        return ownTrip(trips.findByIdForUpdate(id), id, companyId);
    }

    static Trip ownTrip(Optional<Trip> found, UUID id, UUID companyId) {
        return own(found, "Trip", id, Trip::getCompany, companyId);
    }

    private static <T> T own(Optional<T> found, String resource, UUID id, Function<T, Company> companyOf,
            UUID companyId) {
        T entity = found.orElseThrow(() -> new ResourceNotFoundException(resource + " " + id + " not found."));
        if (!companyOf.apply(entity).getId().equals(companyId)) {
            throw new ForbiddenException("The " + resource.toLowerCase(Locale.ROOT) + " belongs to another company.");
        }
        return entity;
    }
}
