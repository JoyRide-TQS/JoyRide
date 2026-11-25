package ua.tqs.joyride.service.operator;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.EnergyType;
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

    /** Vehicles without a battery to charge: the minimum energy level does not apply to them (BR7). */
    private static final Set<EnergyType> FUEL_ONLY = Set.of(EnergyType.DIESEL, EnergyType.PETROL);

    private TripAssignmentRules() {
    }

    /** AC2 to AC5: the vehicle's state, energy level, seats and hub, in that order. */
    public static Optional<String> vehicleProblem(Vehicle vehicle, Trip trip, BigDecimal minEnergyLevel) {
        return notAvailable(vehicle)
                .or(() -> tooLittleEnergy(vehicle, minEnergyLevel))
                .or(() -> tooFewSeats(vehicle, trip.getCapacity()))
                .or(() -> atAnotherHub(vehicle, trip.getHub()));
    }

    /**
     * AC4, AC5, AC7 checked again when an assigned trip changes (agreed with the PO): the trip's vehicle still has the
     * seats and is kept at the (new) departure hub, and its driver's licence is still valid when the (new) end comes.
     * A change that breaks one is refused, so the operator assigns another vehicle or driver first.
     */
    public static Optional<String> changeProblem(Trip trip, Hub hub, int capacity, Instant end) {
        Vehicle vehicle = trip.getVehicle();
        Driver driver = trip.getDriver();
        Optional<String> vehicleProblem = vehicle == null
                ? Optional.empty()
                : tooFewSeats(vehicle, capacity).or(() -> atAnotherHub(vehicle, hub));
        return vehicleProblem.or(() -> driver == null ? Optional.empty() : expiryProblem(driver, end));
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
        return expiryProblem(driver, trip.getScheduledEnd());
    }

    private static Optional<String> expiryProblem(Driver driver, Instant end) {
        LocalDate tripEnds = LocalDate.ofInstant(end, ClockConfig.PLATFORM_ZONE);
        if (!driver.getLicenceExpiry().isBefore(tripEnds)) {
            return Optional.empty();
        }
        return Optional.of(("The driver's licence is not valid for the trip date: it expires on %s, before the trip "
                + "ends on %s.").formatted(driver.getLicenceExpiry(), tripEnds));
    }

    private static Optional<String> notAvailable(Vehicle vehicle) {
        VehicleState state = vehicle.getStatus() == null ? null : vehicle.getStatus().getStatus();
        if (ASSIGNABLE.contains(state)) {
            return Optional.empty();
        }
        String described = state == null ? "without a state" : state.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Optional.of("The vehicle is not available: %s is %s.".formatted(vehicle.getCode(), described));
    }

    /**
     * AC3 with the company's minimum (BR7, SCRUM-70): only vehicles that run on a battery are held to it; diesel and
     * petrol vehicles are not (agreed with the PO).
     */
    private static Optional<String> tooLittleEnergy(Vehicle vehicle, BigDecimal minEnergyLevel) {
        if (vehicle.getEnergyType() != null && FUEL_ONLY.contains(vehicle.getEnergyType())) {
            return Optional.empty();
        }
        BigDecimal level = vehicle.getEnergyLevel();
        if (level != null && level.compareTo(minEnergyLevel) >= 0) {
            return Optional.empty();
        }
        String minimum = minEnergyLevel.stripTrailingZeros().toPlainString() + "%";
        if (level == null) {
            return Optional.of(("The vehicle's energy level is too low: %s has not reported it yet, and trips need at "
                    + "least %s.").formatted(vehicle.getCode(), minimum));
        }
        return Optional.of("The vehicle's energy level is too low: %s has %s%%, and trips need at least %s."
                .formatted(vehicle.getCode(), level.stripTrailingZeros().toPlainString(), minimum));
    }

    private static Optional<String> tooFewSeats(Vehicle vehicle, int capacity) {
        Integer seats = vehicle.getSeatCapacity();
        if (seats != null && seats >= capacity) {
            return Optional.empty();
        }
        return Optional.of("The vehicle does not have enough seats: %s has %s, and the trip takes %d."
                .formatted(vehicle.getCode(), seats == null ? "no seat capacity" : seats, capacity));
    }

    private static Optional<String> atAnotherHub(Vehicle vehicle, Hub departure) {
        Hub kept = vehicle.getHub();
        if (kept != null && kept.getId().equals(departure.getId())) {
            return Optional.empty();
        }
        return Optional.of("The vehicle is not at the trip's departure hub: %s is not kept at %s."
                .formatted(vehicle.getCode(), departure.getName()));
    }
}
