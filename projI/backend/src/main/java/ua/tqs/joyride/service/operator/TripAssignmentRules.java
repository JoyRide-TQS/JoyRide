package ua.tqs.joyride.service.operator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;

/**
 * The rules a vehicle and a driver must meet to be assigned to a trip (SCRUM-56), on their own data only; overlaps
 * with other trips need the database and are checked by {@link TripAssignmentService}. Each rule returns the reason it
 * fails, if it does, so the service can both refuse an assignment and leave out what doesn't fit from the options.
 */
public final class TripAssignmentRules {

    /** The states a vehicle can be assigned in: RESERVED only means it has other trips, which must not overlap. */
    private static final Set<VehicleState> ASSIGNABLE = Set.of(VehicleState.AVAILABLE, VehicleState.RESERVED);

    private TripAssignmentRules() {
    }

    /** AC2 to AC5: the vehicle's state, energy level, seats and hub, in that order. */
    public static Optional<String> vehicleProblem(Vehicle vehicle, Trip trip, BigDecimal minEnergyLevel) {
        return notAvailable(vehicle)
                .or(() -> tooLittleEnergy(vehicle, minEnergyLevel))
                .or(() -> tooFewSeats(vehicle, trip))
                .or(() -> atAnotherHub(vehicle, trip));
    }

    /** AC6: the driver holds the licence category the vehicle requires; a vehicle that states none takes anyone. */
    public static Optional<String> licenceProblem(Driver driver, Vehicle vehicle) {
        LicenceCategory required = vehicle.getLicenceCategory();
        if (required == null || driver.holdsLicence(required)) {
            return Optional.empty();
        }
        return Optional.of("The driver's licence does not allow driving this vehicle: %s requires a %s licence."
                .formatted(vehicle.getCode(), required.name()));
    }

    /** AC7: the licence is valid until the trip ends, all of its expiry day, in Lisbon time. */
    public static Optional<String> expiryProblem(Driver driver, Trip trip) {
        LocalDate tripEnds = LocalDate.ofInstant(trip.getScheduledEnd(), ClockConfig.PLATFORM_ZONE);
        if (!driver.getLicenceExpiry().isBefore(tripEnds)) {
            return Optional.empty();
        }
        return Optional.of("The driver's licence is not valid for the trip date: it expires on %s, before the trip "
                + "ends on %s.".formatted(driver.getLicenceExpiry(), tripEnds));
    }

    private static Optional<String> notAvailable(Vehicle vehicle) {
        VehicleState state = vehicle.getStatus() == null ? null : vehicle.getStatus().getStatus();
        if (ASSIGNABLE.contains(state)) {
            return Optional.empty();
        }
        String described = state == null ? "without a state" : state.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Optional.of("The vehicle is not available: %s is %s.".formatted(vehicle.getCode(), described));
    }

    private static Optional<String> tooLittleEnergy(Vehicle vehicle, BigDecimal minEnergyLevel) {
        BigDecimal level = vehicle.getEnergyLevel();
        if (level != null && level.compareTo(minEnergyLevel) >= 0) {
            return Optional.empty();
        }
        String minimum = minEnergyLevel.stripTrailingZeros().toPlainString() + "%";
        if (level == null) {
            return Optional.of("The vehicle's energy level is too low: %s has not reported it yet, and trips need at "
                    + "least %s.".formatted(vehicle.getCode(), minimum));
        }
        return Optional.of("The vehicle's energy level is too low: %s has %s%%, and trips need at least %s."
                .formatted(vehicle.getCode(), level.stripTrailingZeros().toPlainString(), minimum));
    }

    private static Optional<String> tooFewSeats(Vehicle vehicle, Trip trip) {
        Integer seats = vehicle.getSeatCapacity();
        if (seats != null && seats >= trip.getCapacity()) {
            return Optional.empty();
        }
        return Optional.of("The vehicle does not have enough seats: %s has %s, and the trip takes %d."
                .formatted(vehicle.getCode(), seats == null ? "no seat capacity" : seats, trip.getCapacity()));
    }

    private static Optional<String> atAnotherHub(Vehicle vehicle, Trip trip) {
        Hub hub = vehicle.getHub();
        if (hub != null && hub.getId().equals(trip.getHub().getId())) {
            return Optional.empty();
        }
        return Optional.of("The vehicle is not at the trip's departure hub: %s is not kept at %s."
                .formatted(vehicle.getCode(), trip.getHub().getName()));
    }
}
