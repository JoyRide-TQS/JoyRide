package ua.tqs.joyride.integration.api.operator;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.support.TestCurrentUserConfiguration;
import ua.tqs.joyride.support.TestCurrentUserProvider;

/**
 * REST API of assigning a vehicle and a driver to a trip (SCRUM-56): {@code PUT /api/v1/company/trips/{id}/assignment}
 * and the options, {@code GET .../assignable-vehicles} and {@code .../assignable-drivers}, against PostgreSQL. The
 * rules are unit-tested in {@code TripAssignmentRulesTest} and {@code TripAssignmentServiceTest}; here, what needs the
 * database: the overlap queries, the vehicle's state, the locks, and the status codes. "Now" is 2026-12-01 09:00 UTC;
 * the trip runs on 2026-12-02 from 16:00 to 17:30 UTC.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class,
    TripAssignmentControllerIT.FixedClock.class})
@SuppressWarnings("java:S1192") // the same instants and texts in several requests read better inline
class TripAssignmentControllerIT {

    private static final String TRIPS = "/api/v1/company/trips";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final Instant START = Instant.parse("2026-12-02T16:00:00Z");
    private static final Instant END = Instant.parse("2026-12-02T17:30:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {

        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-12-01T09:00:00Z"), ClockConfig.PLATFORM_ZONE);
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestCurrentUserProvider currentUser;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private HubRepository hubs;

    @Autowired
    private TripRepository trips;

    @Autowired
    private TripStatusRepository tripStatuses;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    @Autowired
    private VehicleTypeRepository vehicleTypes;

    @Autowired
    private DriverRepository drivers;

    private Company companyA;
    private Company companyB;
    private Hub hubA;
    private Trip trip;
    private Vehicle bus;
    private Driver ana;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.requestSpecification = new RequestSpecBuilder()
            .addHeader("Authorization", "Bearer " + TestCurrentUserProvider.BEARER_TOKEN).build();
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        hubA = hubs.save(TestData.hub(companyA, null));
        trip = trip(companyA, hubA, "Ria at sunset", START, END);
        bus = vehicle(companyA, hubA, "BUS-01", VehicleState.AVAILABLE);
        ana = driver(companyA, "Ana", LocalDate.of(2030, 12, 31), LicenceCategory.B, LicenceCategory.D);
        currentUser.logInAsOperatorOf(companyA.getId());
    }

    @AfterEach
    void tearDown() {
        RestAssured.reset();
        currentUser.logOut();
        // Children before parents, for the foreign keys; a driver's licence categories go with the driver
        for (String table : List.of("maintenance_ticket", "trip", "vehicle", "driver", "hub", "company")) {
            jdbc.update("delete from " + table);
        }
    }

    // ----- AC1: assign -----

    @Test
    void assignsTheVehicleAndTheDriverAndReservesTheVehicle() { // AC1
        assign(trip, bus, ana).then().statusCode(200)
            .body("id", equalTo(trip.getId().toString()))
            .body("vehicleId", equalTo(bus.getId().toString()))
            .body("vehicleCode", equalTo("BUS-01"))
            .body("driverId", equalTo(ana.getId().toString()))
            .body("driverName", equalTo("Ana Sample"))
            .body("state", equalTo("SCHEDULED"))
            .body("visibleToTourists", equalTo(true));

        Trip saved = trips.findById(trip.getId()).orElseThrow();
        assertThat(saved.getVehicle().getId()).isEqualTo(bus.getId());
        assertThat(saved.getDriver().getId()).isEqualTo(ana.getId());
        assertThat(stateOf(bus)).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void theCompanysListOfTripsShowsTheAssignment() { // AC1
        assign(trip, bus, ana).then().statusCode(200);

        given().when().get(TRIPS).then().statusCode(200)
            .body("find { it.title == 'Ria at sunset' }.vehicleCode", equalTo("BUS-01"))
            .body("find { it.title == 'Ria at sunset' }.driverName", equalTo("Ana Sample"));
    }

    @Test
    void assignsOnlyADriverAndThenOnlyAVehicle() { // as agreed with the PO: one at a time
        put(trip, Map.of("driverId", ana.getId().toString())).then().statusCode(200)
            .body("driverId", equalTo(ana.getId().toString()))
            .body("vehicleId", nullValue())
            .body("visibleToTourists", equalTo(false));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);

        put(trip, Map.of("vehicleId", bus.getId().toString())).then().statusCode(200)
            .body("driverId", equalTo(ana.getId().toString()))
            .body("vehicleId", equalTo(bus.getId().toString()))
            .body("visibleToTourists", equalTo(true));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void refusesARequestWithNeitherAVehicleNorADriver() {
        put(trip, Map.of()).then().statusCode(400).contentType(PROBLEM_JSON);
    }

    // ----- AC2, AC8: overlaps, with the real queries -----

    @Test
    void aReservedVehicleCanTakeATripThatDoesNotOverlap() { // AC2, as agreed with the PO; 15-min gap (SCRUM-70, BR8)
        Trip evening = trip(companyA, hubA, "Evening canal", Instant.parse("2026-12-02T17:45:00Z"),
                Instant.parse("2026-12-02T18:45:00Z"));
        assign(evening, bus, ana).then().statusCode(200);

        assign(trip, bus, driver(companyA, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.D))
            .then().statusCode(200);

        assertThat(stateOf(bus)).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void refusesAVehicleOnAnOverlappingTrip() { // AC2
        Trip evening = trip(companyA, hubA, "Evening canal", Instant.parse("2026-12-02T17:00:00Z"),
                Instant.parse("2026-12-02T18:00:00Z"));
        assign(evening, bus, ana).then().statusCode(200);

        assign(trip, bus, driver(companyA, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.D))
            .then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", startsWith("The vehicle is already assigned to an overlapping trip"));
        assertThat(trips.findById(trip.getId()).orElseThrow().getVehicle()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = TripState.class, names = {"SCHEDULED", "IN_PROGRESS"})
    void refusesADriverOnAnOverlappingTrip(TripState state) { // AC8
        Trip evening = trip(companyA, hubA, "Evening canal", Instant.parse("2026-12-02T17:00:00Z"),
                Instant.parse("2026-12-02T18:00:00Z"));
        assign(evening, vehicle(companyA, hubA, "BUS-02", VehicleState.AVAILABLE), ana).then().statusCode(200);
        evening = trips.findById(evening.getId()).orElseThrow();
        evening.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        trips.save(evening);

        assign(trip, bus, ana).then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", startsWith("The driver is already assigned to an overlapping trip"));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
    }

    @ParameterizedTest
    @EnumSource(value = TripState.class, names = {"COMPLETED", "CANCELLED"})
    void aTripThatEndedOrWasCancelledIsNoOverlap(TripState state) { // AC8: only SCHEDULED or IN_PROGRESS trips
        Trip evening = trip(companyA, hubA, "Evening canal", Instant.parse("2026-12-02T17:00:00Z"),
                Instant.parse("2026-12-02T18:00:00Z"));
        evening.setDriver(ana);
        evening.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        trips.save(evening);

        assign(trip, bus, ana).then().statusCode(200);
    }

    // ----- AC2 to AC7: one request per rule; the rules themselves are unit-tested -----

    @Test
    void refusesAVehicleThatBreaksARuleAndLeavesItAsItWas() { // AC2 to AC5
        Vehicle inMaintenance = vehicle(companyA, hubA, "MNT-01", VehicleState.UNDER_MAINTENANCE);
        Vehicle lowEnergy = vehicle(companyA, hubA, "LOW-01", VehicleState.AVAILABLE);
        lowEnergy.setEnergyLevel(new BigDecimal("15"));
        Vehicle tukTuk = vehicle(companyA, hubA, "TUK-01", VehicleState.AVAILABLE);
        tukTuk.setSeatCapacity(6);
        Vehicle elsewhere = vehicle(companyA, otherHubOf(companyA), "ILH-01",
                VehicleState.AVAILABLE);
        vehicles.saveAll(List.of(lowEnergy, tukTuk));

        assertRefused(assign(trip, inMaintenance, ana), "The vehicle is not available");
        assertRefused(assign(trip, lowEnergy, ana), "The vehicle's energy level is too low");
        assertRefused(assign(trip, tukTuk, ana), "The vehicle does not have enough seats");
        assertRefused(assign(trip, elsewhere, ana), "The vehicle is not at the trip's departure hub");

        assertThat(stateOf(inMaintenance)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
        for (Vehicle refused : List.of(lowEnergy, tukTuk, elsewhere)) {
            assertThat(stateOf(refused)).isEqualTo(VehicleState.AVAILABLE);
        }
        Trip unchanged = trips.findById(trip.getId()).orElseThrow();
        assertThat(unchanged.getVehicle()).isNull();
        assertThat(unchanged.getDriver()).isNull();
    }

    @Test
    void refusesADriverThatBreaksARule() { // AC6, AC7
        Driver carOnly = driver(companyA, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.B);
        Driver expiring = driver(companyA, "Eva", LocalDate.of(2026, 12, 1), LicenceCategory.D);

        assertRefused(assign(trip, bus, carOnly), "The driver's licence does not allow driving this vehicle");
        assertRefused(assign(trip, bus, expiring), "The driver's licence is not valid for the trip date");
        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
    }

    // ----- AC9: replace -----

    @Test
    void replacingTheVehicleReleasesThePreviousOne() { // AC9
        Vehicle other = vehicle(companyA, hubA, "BUS-02", VehicleState.AVAILABLE);
        assign(trip, bus, ana).then().statusCode(200);

        put(trip, Map.of("vehicleId", other.getId().toString())).then().statusCode(200)
            .body("vehicleId", equalTo(other.getId().toString()))
            .body("driverId", equalTo(ana.getId().toString()));

        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
        assertThat(stateOf(other)).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void aReplacedVehicleWithAnotherScheduledTripStaysReserved() { // AC9
        Trip evening = trip(companyA, hubA, "Evening canal", Instant.parse("2026-12-02T18:00:00Z"),
                Instant.parse("2026-12-02T19:00:00Z"));
        assign(trip, bus, ana).then().statusCode(200);
        assign(evening, bus, ana).then().statusCode(200);

        put(trip, Map.of("vehicleId", vehicle(companyA, hubA, "BUS-02", VehicleState.AVAILABLE).getId().toString()))
            .then().statusCode(200);

        assertThat(stateOf(bus)).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void cancellingTheTripReleasesItsVehicle() { // agreed with the PO, with SCRUM-55 AC6
        assign(trip, bus, ana).then().statusCode(200);

        given().contentType(ContentType.JSON).body(Map.of("state", "CANCELLED"))
            .when().put(TRIPS + "/" + trip.getId() + "/state")
            .then().statusCode(200);

        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
    }

    // ----- Agreed with the PO: a vehicle out of service leaves its trips -----

    @Test
    void aVehicleSentToMaintenanceLeavesItsScheduledTripsWhichKeepTheirDriver() {
        Trip evening = trip(companyA, hubA, "Evening canal", Instant.parse("2026-12-02T18:00:00Z"),
                Instant.parse("2026-12-02T19:00:00Z"));
        assign(trip, bus, ana).then().statusCode(200);
        assign(evening, bus, ana).then().statusCode(200);

        String ticketId = openMaintenanceTicket(bus).then().statusCode(201) // SCRUM-66: only a ticket does it
            .extract().path("id");
        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);

        for (Trip left : List.of(trip, evening)) {
            Trip saved = trips.findById(left.getId()).orElseThrow();
            assertThat(saved.getVehicle()).isNull();
            assertThat(saved.getDriver().getId()).isEqualTo(ana.getId());
        }
        given().when().get(TRIPS + "/" + trip.getId()).then().statusCode(200)
            .body("vehicleId", nullValue())
            .body("driverName", equalTo("Ana Sample"))
            .body("visibleToTourists", equalTo(false));

        // Back in service when its ticket is closed as repaired (SCRUM-67): it has no trip, so AVAILABLE, not RESERVED
        for (String state : List.of("ASSIGNED", "IN_PROGRESS")) {
            changeTicketState(ticketId, Map.of("state", state)).then().statusCode(200);
        }
        changeTicketState(ticketId, Map.of("state", "CLOSED", "outcome", "REPAIRED")).then().statusCode(200)
            .body("vehicleState", equalTo("AVAILABLE"));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void aTripThatEndedKeepsTheVehicleItRanWith() { // only scheduled trips lose it
        Trip earlier = trip(companyA, hubA, "Morning canal", Instant.parse("2026-11-30T10:00:00Z"),
                Instant.parse("2026-11-30T11:00:00Z"));
        earlier.setVehicle(bus);
        earlier.setStatus(tripStatuses.findByStatus(TripState.COMPLETED).orElseThrow());
        trips.save(earlier);

        openMaintenanceTicket(bus).then().statusCode(201);

        assertThat(trips.findById(earlier.getId()).orElseThrow().getVehicle().getId()).isEqualTo(bus.getId());
    }

    // ----- AC10, AC11: only the company's scheduled trips, vehicles and drivers -----

    @ParameterizedTest
    @EnumSource(value = TripState.class, names = {"IN_PROGRESS", "COMPLETED", "CANCELLED"})
    void refusesATripThatIsNotScheduled(TripState state) { // AC10
        trip.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        trips.save(trip);

        assertRefused(assign(trip, bus, ana), "Only scheduled trips can be assigned");
        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void refusesAnotherCompanysTripVehicleOrDriver() { // AC11
        Hub hubB = hubs.save(TestData.hub(companyB, null));
        Trip theirTrip = trip(companyB, hubB, "Douro at noon", START, END);
        Vehicle theirVehicle = vehicle(companyB, hubB, "PRT-01", VehicleState.AVAILABLE);
        Driver theirDriver = driver(companyB, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.D);

        assign(trip, theirVehicle, ana).then().statusCode(403).contentType(PROBLEM_JSON);
        assign(trip, bus, theirDriver).then().statusCode(403).contentType(PROBLEM_JSON);
        assign(theirTrip, theirVehicle, theirDriver).then().statusCode(403).contentType(PROBLEM_JSON);

        assertThat(trips.findById(trip.getId()).orElseThrow().getVehicle()).isNull();
        assertThat(trips.findById(theirTrip.getId()).orElseThrow().getVehicle()).isNull();
        assertThat(stateOf(theirVehicle)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void aTripVehicleOrDriverThatDoesNotExistIsNotFound() {
        put(trip.getId(), Map.of("vehicleId", UUID.randomUUID().toString())).then().statusCode(404);
        put(trip.getId(), Map.of("driverId", UUID.randomUUID().toString())).then().statusCode(404);
        put(UUID.randomUUID(), Map.of("vehicleId", bus.getId().toString())).then().statusCode(404);
    }

    @Test
    void onlyOperatorsAssign() {
        currentUser.logInAsTourist(UUID.randomUUID());

        assign(trip, bus, ana).then().statusCode(403);
        given().when().get(TRIPS + "/" + trip.getId() + "/assignable-vehicles").then().statusCode(403);
    }

    // ----- Options: the company's vehicles and drivers that fit the trip -----

    @Test
    void offersTheVehiclesAndDriversThatFitTheTrip() { // AC11, agreed with the PO
        Vehicle lowEnergy = vehicle(companyA, hubA, "LOW-01", VehicleState.AVAILABLE);
        lowEnergy.setEnergyLevel(new BigDecimal("15"));
        vehicles.save(lowEnergy);
        vehicle(companyA, hubA, "MNT-01", VehicleState.UNDER_MAINTENANCE);
        vehicle(companyA, hubA, "AAA-01", VehicleState.AVAILABLE);
        vehicle(companyA, otherHubOf(companyA), "ILH-01", VehicleState.AVAILABLE);
        Hub hubB = hubs.save(TestData.hub(companyB, null));
        vehicle(companyB, hubB, "PRT-01", VehicleState.AVAILABLE);
        driver(companyA, "Old", LocalDate.of(2026, 12, 1), LicenceCategory.D);
        driver(companyB, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.D);

        given().when().get(TRIPS + "/" + trip.getId() + "/assignable-vehicles").then().statusCode(200)
            .body("code", contains("AAA-01", "BUS-01"))
            .body("[1].state", equalTo("AVAILABLE"));
        given().when().get(TRIPS + "/" + trip.getId() + "/assignable-drivers").then().statusCode(200)
            .body("firstName", contains("Ana"))
            .body("[0].licenceCategories", contains("B", "D"));
    }

    @Test
    void theOptionsLeaveOutWhatOverlapsAndFollowTheChosenLicence() { // AC2, AC6, AC8
        Trip evening = trip(companyA, hubA, "Evening canal", Instant.parse("2026-12-02T17:00:00Z"),
                Instant.parse("2026-12-02T18:00:00Z"));
        Vehicle busy = vehicle(companyA, hubA, "BSY-01", VehicleState.AVAILABLE);
        Driver busyDriver = driver(companyA, "Eva", LocalDate.of(2030, 12, 31), LicenceCategory.D);
        assign(evening, busy, busyDriver).then().statusCode(200);
        Vehicle van = vehicle(companyA, hubA, "VAN-01", VehicleState.AVAILABLE);
        van.setLicenceCategory(LicenceCategory.B);
        vehicles.save(van);
        Driver carOnly = driver(companyA, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.B);

        given().queryParam("driverId", carOnly.getId().toString())
            .when().get(TRIPS + "/" + trip.getId() + "/assignable-vehicles").then().statusCode(200)
            .body("code", contains("VAN-01"));
        given().queryParam("vehicleId", bus.getId().toString())
            .when().get(TRIPS + "/" + trip.getId() + "/assignable-drivers").then().statusCode(200)
            .body("firstName", contains("Ana"));
    }

    @Test
    void theOptionsOfAnotherCompanysTripAreDenied() { // AC11
        Trip theirTrip = trip(companyB, hubs.save(TestData.hub(companyB, null)), "Douro at noon", START, END);

        given().when().get(TRIPS + "/" + theirTrip.getId() + "/assignable-vehicles").then().statusCode(403);
        given().when().get(TRIPS + "/" + theirTrip.getId() + "/assignable-drivers").then().statusCode(403);
    }

    // ----- Concurrency -----

    /**
     * Two operators assign the same driver to two overlapping trips at the same time: the driver is locked while the
     * overlaps are checked, so only one of them succeeds (AC8).
     */
    @Test
    void theSameDriverCannotBeAssignedToTwoOverlappingTripsAtOnce() throws Exception {
        Trip evening = trip(companyA, hubA, "Evening canal", Instant.parse("2026-12-02T17:00:00Z"),
                Instant.parse("2026-12-02T18:00:00Z"));
        Vehicle other = vehicle(companyA, hubA, "BUS-02", VehicleState.AVAILABLE);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> pending = new ArrayList<>();
            for (Map.Entry<Trip, Vehicle> pair : List.of(Map.entry(trip, bus), Map.entry(evening, other))) {
                pending.add(executor.submit(() -> {
                    go.await();
                    return assign(pair.getKey(), pair.getValue(), ana).statusCode();
                }));
            }
            go.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : pending) {
                statuses.add(result.get(30, TimeUnit.SECONDS));
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 422);
        } finally {
            executor.shutdownNow();
        }
        long tripsWithAna = trips.findAll().stream()
                .filter(saved -> saved.getDriver() != null && saved.getDriver().getId().equals(ana.getId()))
                .count();
        assertThat(tripsWithAna).isEqualTo(1);
    }

    // ----- Requests -----

    private static Response assign(Trip target, Vehicle vehicle, Driver driver) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("vehicleId", vehicle.getId().toString());
        body.put("driverId", driver.getId().toString());
        return put(target, body);
    }

    private static Response openMaintenanceTicket(Vehicle vehicle) {
        return given().contentType(ContentType.JSON)
            .body(Map.of("vehicleId", vehicle.getId(), "title", "Broken engine", "priority", "HIGH"))
            .when().post("/api/v1/maintenance-tickets");
    }

    private static Response changeTicketState(String ticketId, Map<String, ?> body) {
        return given().contentType(ContentType.JSON).body(body)
            .when().put("/api/v1/maintenance-tickets/" + ticketId + "/state");
    }

    private static Response put(Trip target, Map<String, Object> body) {
        return put(target.getId(), body);
    }

    private static Response put(UUID tripId, Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().put(TRIPS + "/" + tripId + "/assignment");
    }

    private static void assertRefused(Response response, String reason) {
        response.then().statusCode(422).contentType(PROBLEM_JSON).body("detail", startsWith(reason));
    }

    // ----- Data -----

    private Trip trip(Company company, Hub hub, String title, Instant start, Instant end) {
        Trip created = TestData.trip(company, hub, null);
        created.setTitle(title);
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
                + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setScheduledStart(start);
        created.setScheduledEnd(end);
        created.setCapacity(20);
        created.setPrice(new BigDecimal("15.00"));
        created.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        return trips.save(created);
    }

    /** A vehicle that meets every rule for the trip: 80% energy, 20 seats, licence D. */
    private Vehicle vehicle(Company company, Hub hub, String code, VehicleState state) {
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        vehicle.setEnergyLevel(new BigDecimal("80"));
        vehicle.setLicenceCategory(LicenceCategory.D);
        return vehicles.save(vehicle);
    }

    private Driver driver(Company company, String firstName, LocalDate expiry, LicenceCategory first,
            LicenceCategory... others) {
        Driver driver = TestData.driverWithUniqueLicence(company);
        driver.setFname(firstName);
        driver.setLname("Sample");
        driver.setLicenceCategories(EnumSet.of(first, others));
        driver.setLicenceExpiry(expiry);
        return drivers.save(driver);
    }

    /** A second hub of the company: hub names are unique within a company. */
    private Hub otherHubOf(Company company) {
        Hub hub = TestData.hub(company, null);
        hub.setName("Ilhavo Hub");
        return hubs.save(hub);
    }

    private VehicleState stateOf(Vehicle vehicle) {
        Vehicle saved = vehicles.findById(vehicle.getId()).orElseThrow();
        return vehicleStatuses.findById(saved.getStatus().getId()).orElseThrow().getStatus();
    }
}
