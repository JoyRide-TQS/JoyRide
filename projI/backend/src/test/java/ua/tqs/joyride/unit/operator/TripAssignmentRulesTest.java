package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.tqs.joyride.unit.support.TestEntities.vehicleStatus;
import static ua.tqs.joyride.unit.support.TestEntities.withId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleStatus;
import ua.tqs.joyride.service.operator.TripAssignmentRules;

/**
 * The rules a vehicle and a driver must meet to be assigned to a trip (SCRUM-56), without the database: the
 * vehicle's state (AC2), energy level (AC3), seats (AC4) and hub (AC5); the driver's licence categories (AC6) and
 * expiry (AC7). Overlaps with other trips (AC2, AC8) need the trips, so {@code TripAssignmentServiceTest} checks them.
 * The trip runs on 2026-12-02 from 16:00 to 17:30 UTC (the same time in Lisbon, in winter).
 */
class TripAssignmentRulesTest {

    private static final BigDecimal MIN_ENERGY = new BigDecimal("20");

    private Hub hub;
    private Trip trip;
    private Vehicle vehicle;

    @BeforeEach
    void setUp() {
        hub = withId(new Hub());
        trip = withId(new Trip());
        trip.setHub(hub);
        trip.setCapacity(20);
        trip.setScheduledStart(Instant.parse("2026-12-02T16:00:00Z"));
        trip.setScheduledEnd(Instant.parse("2026-12-02T17:30:00Z"));
        vehicle = vehicle(VehicleState.AVAILABLE, "80", 20, hub, LicenceCategory.D);
    }

    @Nested
    class Vehicles {

        @Test
        void aVehicleThatMeetsEveryRuleHasNoProblem() { // AC1
            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY)).isEmpty();
        }

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"AVAILABLE", "RESERVED"})
        void anAvailableOrReservedVehicleCanBeAssigned(VehicleState state) { // AC2; overlaps are checked apart
            vehicle.getStatus().setStatus(state);

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY)).isEmpty();
        }

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"IN_USE", "UNDER_MAINTENANCE", "INACTIVE", "RETIRED"})
        void anyOtherStateIsNotAvailable(VehicleState state) { // AC2
            vehicle.getStatus().setStatus(state);

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                    .hasValueSatisfying(problem -> assertThat(problem)
                            .startsWith("The vehicle is not available")
                            .contains(vehicle.getCode()));
        }

        @ParameterizedTest
        @CsvSource({"19.99, true", "20, false", "20.00, false", "100, false", "0, true"})
        void theEnergyLevelMustReachTheMinimum(String level, boolean tooLow) { // AC3: the minimum itself is enough
            vehicle.setEnergyLevel(new BigDecimal(level));

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY).isPresent()).isEqualTo(tooLow);
            if (tooLow) {
                assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                        .hasValueSatisfying(problem -> assertThat(problem)
                                .startsWith("The vehicle's energy level is too low")
                                .contains("20%"));
            }
        }

        @ParameterizedTest
        @CsvSource({"19, true", "20, false", "40, false"})
        void theSeatsMustHoldTheTripsCapacity(int seats, boolean tooFew) { // AC4
            vehicle.setSeatCapacity(seats);

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY).isPresent()).isEqualTo(tooFew);
            if (tooFew) {
                assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                        .hasValueSatisfying(problem -> assertThat(problem)
                                .startsWith("The vehicle does not have enough seats")
                                .contains("19", "20"));
            }
        }

        @Test
        void aVehicleWithoutASeatCapacityHasNotEnoughSeats() { // AC4: vehicles stored before SCRUM-52
            vehicle.setSeatCapacity(null);

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                    .hasValueSatisfying(problem -> assertThat(problem)
                            .startsWith("The vehicle does not have enough seats"));
        }

        @Test
        void aVehicleWithoutAHubIsNotAtTheDepartureHub() { // AC5
            vehicle.setHub(null);

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                    .hasValueSatisfying(problem -> assertThat(problem)
                            .startsWith("The vehicle is not at the trip's departure hub"));
        }

        @Test
        void theStateIsReportedFirst() { // AC2 before AC3 to AC5: the most basic reason
            vehicle.getStatus().setStatus(VehicleState.RETIRED);
            vehicle.setEnergyLevel(BigDecimal.ONE);
            vehicle.setSeatCapacity(1);

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                    .hasValueSatisfying(problem -> assertThat(problem).startsWith("The vehicle is not available"));
        }
    }

    /**
     * SCRUM-70: the minimum energy level is the company's (30% by default) and is for vehicles that run on a battery;
     * diesel and petrol vehicles are not held to it (agreed with the PO).
     */
    @Nested
    class EnergyByEnergyType {

        private final BigDecimal companyMinimum = new BigDecimal("30");

        @ParameterizedTest(name = "{0} at 5% refused: {1}")
        @CsvSource({"ELECTRIC, true", "HYBRID, true", "DIESEL, false", "PETROL, false"})
        void onlyBatteryVehiclesNeedTheMinimum(EnergyType energyType, boolean refused) {
            vehicle.setEnergyType(energyType);
            vehicle.setEnergyLevel(new BigDecimal("5"));

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, companyMinimum).isPresent())
                    .isEqualTo(refused);
        }

        @ParameterizedTest(name = "electric at {0}% refused: {1}")
        @CsvSource({"29.99, true", "30, false", "31, false"})
        void anElectricVehicleNeedsTheCompanysMinimum(String level, boolean refused) { // AC11, BR7
            vehicle.setEnergyType(EnergyType.ELECTRIC);
            vehicle.setEnergyLevel(new BigDecimal(level));

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, companyMinimum).isPresent())
                    .isEqualTo(refused);
        }

        @Test
        void aFuelVehicleWithNoReportedLevelCanBeAssigned() {
            vehicle.setEnergyType(EnergyType.DIESEL);
            vehicle.setEnergyLevel(null);

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, companyMinimum)).isEmpty();
        }
    }

    @Nested
    class Licences {

        @ParameterizedTest
        @CsvSource({"B, false", "D, false", "A, false", "C, true", "BOAT, true", "AM, true"})
        void theDriverMustHoldTheVehiclesCategory(LicenceCategory required, boolean refused) { // AC6
            Driver driver = driver(LocalDate.of(2030, 12, 31), LicenceCategory.A, LicenceCategory.B,
                    LicenceCategory.D);
            vehicle.setLicenceCategory(required);

            assertThat(TripAssignmentRules.licenceProblem(driver, vehicle).isPresent()).isEqualTo(refused);
            if (refused) {
                assertThat(TripAssignmentRules.licenceProblem(driver, vehicle))
                        .hasValueSatisfying(problem -> assertThat(problem)
                                .startsWith("The driver's licence does not allow driving this vehicle")
                                .contains(required.name()));
            }
        }

        @Test
        void noLicenceAllowsAVehicleThatRequiresNone() { // AC6: vehicles stored before SCRUM-52 state no licence
            vehicle.setLicenceCategory(null);

            assertThat(TripAssignmentRules.licenceProblem(driver(LocalDate.of(2030, 12, 31), LicenceCategory.B),
                    vehicle)).isEmpty();
        }

        @ParameterizedTest
        @CsvSource({"2026-12-01, true", "2026-12-02, false", "2030-12-31, false"})
        void theLicenceMustBeValidUntilTheTripEnds(LocalDate expiry, boolean refused) { // AC7: valid all that day
            Driver driver = driver(expiry, LicenceCategory.D);

            assertThat(TripAssignmentRules.expiryProblem(driver, trip).isPresent()).isEqualTo(refused);
            if (refused) {
                assertThat(TripAssignmentRules.expiryProblem(driver, trip))
                        .hasValueSatisfying(problem -> assertThat(problem)
                                .startsWith("The driver's licence is not valid for the trip date")
                                .contains("2026-12-01"));
            }
        }

        @Test
        void theTripDateIsTheDateInLisbon() { // AC7: 23:30 UTC on 1 July is already 2 July in Lisbon (UTC+1)
            trip.setScheduledStart(Instant.parse("2026-07-01T22:00:00Z"));
            trip.setScheduledEnd(Instant.parse("2026-07-01T23:30:00Z"));

            assertThat(TripAssignmentRules.expiryProblem(driver(LocalDate.of(2026, 7, 1), LicenceCategory.D), trip))
                    .isPresent();
            assertThat(TripAssignmentRules.expiryProblem(driver(LocalDate.of(2026, 7, 2), LicenceCategory.D), trip))
                    .isEmpty();
        }

        @Test
        void aLicenceThatExpiresBeforeAMultiDayTripEndsIsRefused() { // AC7: the end counts, not the start
            trip.setScheduledEnd(Instant.parse("2026-12-03T10:00:00Z"));

            assertThat(TripAssignmentRules.expiryProblem(driver(LocalDate.of(2026, 12, 2), LicenceCategory.D), trip))
                    .isPresent();
        }
    }

    /**
     * BR9, pairwise: the 12 cases cover every pair of values of {@code pairwise/br9.txt} (of 108 combinations). The
     * category and the expiry are checked apart, so one problem never hides the other.
     */
    @Nested
    class LicencePairwise {

        @ParameterizedTest(name = "requires {0}, holds {1} until {2}, trip ends {3}: wrong category {4}, expired {5}")
        @CsvSource({
            "B,    B,    2026-07-01, 2026-07-01T23:30:00Z, false, true",
            "B,    B+D,  2026-12-02, 2026-12-02T17:30:00Z, false, false",
            "B,    BOAT, 2030-12-31, 2026-12-03T10:00:00Z, true,  false",
            "B,    D,    2030-12-31, 2026-12-03T10:00:00Z, true,  false",
            "BOAT, B,    2026-12-03, 2026-12-03T10:00:00Z, true,  false",
            "BOAT, B+D,  2030-12-31, 2026-07-01T23:30:00Z, true,  false",
            "BOAT, BOAT, 2026-07-02, 2026-07-01T23:30:00Z, false, false",
            "BOAT, D,    2026-12-01, 2026-12-02T17:30:00Z, true,  true",
            "D,    B,    2030-12-31, 2026-12-02T17:30:00Z, true,  false",
            "D,    B+D,  2026-12-02, 2026-12-03T10:00:00Z, false, true",
            "D,    BOAT, 2026-12-01, 2026-12-02T17:30:00Z, true,  true",
            "D,    D,    2026-07-02, 2026-07-01T23:30:00Z, false, false"
        })
        void theLicenceMustHaveTheCategoryAndBeValidUntilTheTripEnds(LicenceCategory required, String held,
                LocalDate expiry, Instant tripEnds, boolean wrongCategory, boolean expired) {
            Driver driver = driver(expiry, required);
            driver.setLicenceCategories(Arrays.stream(held.split("\\+"))
                    .map(LicenceCategory::valueOf).collect(Collectors.toSet()));
            vehicle.setLicenceCategory(required);
            trip.setScheduledEnd(tripEnds);

            assertThat(TripAssignmentRules.licenceProblem(driver, vehicle).isPresent())
                    .as("wrong category").isEqualTo(wrongCategory);
            assertThat(TripAssignmentRules.expiryProblem(driver, trip).isPresent())
                    .as("expired").isEqualTo(expired);
        }
    }

    /**
     * AC4, AC5, AC7 checked again when an assigned trip changes (agreed with the PO): the new capacity, departure hub
     * and end must still fit its vehicle and driver.
     */
    @Nested
    class ChangedTrip {

        private Driver driver;

        @BeforeEach
        void assign() {
            driver = driver(LocalDate.of(2026, 12, 2), LicenceCategory.D);
            trip.setVehicle(vehicle);
            trip.setDriver(driver);
        }

        @Test
        void aChangeThatStillFitsHasNoProblem() {
            assertThat(TripAssignmentRules.changeProblem(trip, hub, 20, trip.getScheduledEnd())).isEmpty();
        }

        @Test
        void aCapacityAboveTheVehiclesSeatsIsRefused() { // AC4
            assertThat(TripAssignmentRules.changeProblem(trip, hub, 21, trip.getScheduledEnd()))
                    .hasValue("The vehicle does not have enough seats: BUS-01 has 20, and the trip takes 21.");
        }

        @Test
        void anotherDepartureHubIsRefused() { // AC5
            Hub ilhavo = withId(new Hub());
            ilhavo.setName("Ilhavo Hub");

            assertThat(TripAssignmentRules.changeProblem(trip, ilhavo, 20, trip.getScheduledEnd()))
                    .hasValue("The vehicle is not at the trip's departure hub: BUS-01 is not kept at Ilhavo Hub.");
        }

        @Test
        void anEndAfterTheDriversLicenceExpiresIsRefused() { // AC7: the licence expires on 2 December
            assertThat(TripAssignmentRules.changeProblem(trip, hub, 20, Instant.parse("2026-12-03T00:30:00Z")))
                    .hasValue("The driver's licence is not valid for the trip date: it expires on 2026-12-02, "
                            + "before the trip ends on 2026-12-03.");
        }

        @Test
        void anEndOnTheDayTheLicenceExpiresIsAccepted() { // AC7: valid all of its expiry day, in Lisbon
            assertThat(TripAssignmentRules.changeProblem(trip, hub, 20, Instant.parse("2026-12-02T23:59:00Z")))
                    .isEmpty();
        }

        @Test
        void aTripWithoutVehicleOrDriverHasNothingToFit() {
            trip.setVehicle(null);
            trip.setDriver(null);

            assertThat(TripAssignmentRules.changeProblem(trip, withId(new Hub()), 99, Instant.parse(
                    "2027-01-01T10:00:00Z"))).isEmpty();
        }

        @Test
        void aTripWithOnlyADriverChecksOnlyTheLicence() {
            trip.setVehicle(null);

            assertThat(TripAssignmentRules.changeProblem(trip, withId(new Hub()), 99, trip.getScheduledEnd()))
                    .isEmpty();
            assertThat(TripAssignmentRules.changeProblem(trip, hub, 20, Instant.parse("2026-12-03T00:30:00Z")))
                    .isPresent();
        }
    }

    /** The full text of each refusal, as the operator reads it: no placeholder is left unfilled. */
    @Nested
    class Messages {

        @Test
        void aVehicleInAnotherState() {
            vehicle.getStatus().setStatus(VehicleState.UNDER_MAINTENANCE);

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                    .hasValue("The vehicle is not available: BUS-01 is under maintenance.");
        }

        @Test
        void aVehicleThatHasNotReportedItsEnergyLevel() { // AC3: an unknown level is not enough
            vehicle.setEnergyLevel(null);

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                    .hasValue("The vehicle's energy level is too low: BUS-01 has not reported it yet, and trips need "
                            + "at least 20%.");
        }

        @Test
        void aVehicleWithTooLittleEnergy() {
            vehicle.setEnergyLevel(new BigDecimal("15.50"));

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                    .hasValue("The vehicle's energy level is too low: BUS-01 has 15.5%, and trips need at least 20%.");
        }

        @Test
        void aVehicleWithTooFewSeats() {
            vehicle.setSeatCapacity(6);

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                    .hasValue("The vehicle does not have enough seats: BUS-01 has 6, and the trip takes 20.");
        }

        @Test
        void aVehicleAtAnotherHub() { // AC5: it must be at the trip's departure hub
            hub.setName("Aveiro Hub");
            vehicle.setHub(withId(new Hub()));

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                    .hasValue("The vehicle is not at the trip's departure hub: BUS-01 is not kept at Aveiro Hub.");
        }

        @Test
        void aDriverWithoutTheVehiclesLicence() {
            assertThat(TripAssignmentRules.licenceProblem(driver(LocalDate.of(2030, 12, 31), LicenceCategory.B),
                    vehicle))
                    .hasValue("The driver's licence does not allow driving this vehicle: BUS-01 requires a D licence.");
        }

        @Test
        void aLicenceThatExpiresBeforeTheTripEnds() {
            assertThat(TripAssignmentRules.expiryProblem(driver(LocalDate.of(2026, 12, 1), LicenceCategory.D), trip))
                    .hasValue("The driver's licence is not valid for the trip date: it expires on 2026-12-01, "
                            + "before the trip ends on 2026-12-02.");
        }
    }

    // ---------------------------------------------------------------------------------------------------------------

    private static Vehicle vehicle(VehicleState state, String energy, int seats, Hub hub, LicenceCategory licence) {
        VehicleStatus status = vehicleStatus(state);
        Vehicle vehicle = withId(new Vehicle());
        vehicle.setCode("BUS-01");
        vehicle.setStatus(status);
        vehicle.setEnergyLevel(new BigDecimal(energy));
        vehicle.setSeatCapacity(seats);
        vehicle.setHub(hub);
        vehicle.setLicenceCategory(licence);
        return vehicle;
    }

    private static Driver driver(LocalDate expiry, LicenceCategory first, LicenceCategory... others) {
        Driver driver = withId(new Driver());
        driver.setFname("Ana");
        driver.setLname("Sample");
        driver.setLicenceCategories(EnumSet.of(first, others));
        driver.setLicenceExpiry(expiry);
        return driver;
    }
}
