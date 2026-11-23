package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Driver;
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

        @Test
        void aVehicleThatNeverReportedItsEnergyLevelIsRefused() { // AC3: an unknown level is not enough
            vehicle.setEnergyLevel(null);

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                    .hasValueSatisfying(problem -> assertThat(problem)
                            .startsWith("The vehicle's energy level is too low"));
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
        void theVehicleMustBeAtTheTripsDepartureHub() { // AC5
            vehicle.setHub(withId(new Hub()));

            assertThat(TripAssignmentRules.vehicleProblem(vehicle, trip, MIN_ENERGY))
                    .hasValueSatisfying(problem -> assertThat(problem)
                            .startsWith("The vehicle is not at the trip's departure hub"));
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

    // ---------------------------------------------------------------------------------------------------------------

    private static Vehicle vehicle(VehicleState state, String energy, int seats, Hub hub, LicenceCategory licence) {
        VehicleStatus status = new VehicleStatus();
        status.setStatus(state);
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

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
