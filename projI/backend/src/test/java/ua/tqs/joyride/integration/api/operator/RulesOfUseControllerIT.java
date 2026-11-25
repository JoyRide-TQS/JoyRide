package ua.tqs.joyride.integration.api.operator;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.Hub;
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
 * REST API of the rules of use of the operator's company (SCRUM-70): {@code GET} and {@code PUT
 * /api/v1/company/rules}, and the rules applied where they matter: a trip's duration (AC8) and opening hours (AC9) when
 * it is created or changed, the hub's opening hours (AC3, BR31) with the scheduled trips they leave out (AC13), and the
 * turnaround gap (BR8) and minimum energy level (BR7) when a vehicle or driver is assigned. Real data in PostgreSQL.
 * "Now" is 2026-12-01 10:00 UTC (10:00 in Lisbon, winter); the trips are on 2 December.
 * <p>
 * A company that never saved its rules has the platform's defaults (AC1): trips of 30 min to 8 h, a booking cutoff of
 * 30 min, a payment hold of 15 min, a minimum energy level of 30% and a turnaround gap of 15 min.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class, RulesOfUseControllerIT.FixedClock.class})
@SuppressWarnings("java:S1192") // the same texts in several requests read better inline
class RulesOfUseControllerIT {

    private static final String RULES = "/api/v1/company/rules";
    private static final String TRIPS = "/api/v1/company/trips";
    private static final String HUBS = "/api/v1/hubs";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {

        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE);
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
    private VehicleRepository vehicles;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    @Autowired
    private VehicleTypeRepository vehicleTypes;

    @Autowired
    private DriverRepository drivers;

    @Autowired
    private TripRepository trips;

    @Autowired
    private TripStatusRepository tripStatuses;

    private Company companyA;
    private Company companyB;
    /** Open from 09:00 to 19:00. */
    private Hub hub;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.requestSpecification = new RequestSpecBuilder()
            .addHeader("Authorization", "Bearer " + TestCurrentUserProvider.BEARER_TOKEN).build();
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        hub = hubs.save(TestData.hub(companyA, null));
        currentUser.logInAsOperatorOf(companyA.getId());
    }

    @AfterEach
    void tearDown() {
        RestAssured.reset();
        currentUser.logOut();
        // Children before parents, for the foreign keys; a driver's licence categories go with the driver
        for (String table : List.of("booking", "trip", "vehicle", "driver", "hub", "company_rules", "company")) {
            jdbc.update("delete from " + table);
        }
    }

    // ----- AC1, AC7, AC11, AC14: the company's rules -----

    @Nested
    class CompanyRules {

        @Test
        void aCompanyThatNeverSavedItsRulesHasTheDefaults() { // AC1
            given().when().get(RULES).then().statusCode(200)
                .body("minTripMinutes", equalTo(30))
                .body("maxTripMinutes", equalTo(480))
                .body("bookingCutoffMinutes", equalTo(30))
                .body("paymentHoldMinutes", equalTo(15))
                .body("minEnergyLevel", equalTo(30))
                .body("turnaroundGapMinutes", equalTo(15));
        }

        @Test
        void savesTheRules() { // AC7, AC11
            put(rules(30, 480, 45, 10, "40", 20)).then().statusCode(200)
                .body("bookingCutoffMinutes", equalTo(45))
                .body("paymentHoldMinutes", equalTo(10))
                .body("minEnergyLevel", equalTo(40))
                .body("turnaroundGapMinutes", equalTo(20));

            given().when().get(RULES).then().statusCode(200)
                .body("minTripMinutes", equalTo(30))
                .body("maxTripMinutes", equalTo(480))
                .body("bookingCutoffMinutes", equalTo(45))
                .body("paymentHoldMinutes", equalTo(10))
                .body("minEnergyLevel", equalTo(40))
                .body("turnaroundGapMinutes", equalTo(20));
        }

        @Test
        void savingAgainChangesTheSameRules() {
            put(rules(30, 480, 45, 10, "40", 20)).then().statusCode(200);
            put(rules(60, 240, 30, 15, "30", 15)).then().statusCode(200);

            given().when().get(RULES).then().body("minTripMinutes", equalTo(60)).body("maxTripMinutes", equalTo(240));
            assertThat(jdbc.queryForObject("select count(*) from company_rules where company_id = ?", Long.class,
                companyA.getId())).isEqualTo(1);
        }

        @ParameterizedTest(name = "{0} = {1} is refused")
        @CsvSource({
            "minTripMinutes,       0",   // AC7: zero
            "minTripMinutes,       -5",  // AC7: negative
            "maxTripMinutes,       0",
            "bookingCutoffMinutes, -1",  // AC11: a negative time
            "paymentHoldMinutes,   0",   // AC11: no time at all to pay
            "paymentHoldMinutes,   -1",
            "turnaroundGapMinutes, -1",
            "minEnergyLevel,       -0.01", // AC11: below 0%
            "minEnergyLevel,       100.01", // AC11: above 100%
        })
        void refusesAnInvalidValueAndKeepsThePreviousRules(String field, String value) { // AC7, AC11
            put(rules(30, 480, 45, 10, "40", 20)).then().statusCode(200);
            Map<String, Object> invalid = rules(30, 480, 45, 10, "40", 20);
            invalid.put(field, new BigDecimal(value));

            put(invalid).then().statusCode(400)
                .contentType("application/problem+json")
                .body("errors", hasKey(field));

            given().when().get(RULES).then().body("bookingCutoffMinutes", equalTo(45))
                .body("paymentHoldMinutes", equalTo(10));
        }

        @Test
        void refusesAMinimumAboveTheMaximum() { // AC7
            put(rules(481, 480, 30, 15, "30", 15)).then().statusCode(400)
                .body("errors", hasKey("minTripMinutesAtMostMax"));

            given().when().get(RULES).then().body("minTripMinutes", equalTo(30));
        }

        @Test
        void acceptsTheLimitsOfTheEnergyLevelAndAMinimumEqualToTheMaximum() {
            put(rules(60, 60, 0, 1, "0", 0)).then().statusCode(200);
            put(rules(60, 60, 0, 1, "100", 0)).then().statusCode(200);
        }

        @Test
        void refusesMissingValues() {
            Map<String, Object> missing = rules(30, 480, 30, 15, "30", 15);
            missing.remove("paymentHoldMinutes");

            put(missing).then().statusCode(400).body("errors", hasKey("paymentHoldMinutes"));
        }

        @Test
        void theRulesAreAlwaysThoseOfTheOperatorsOwnCompany() { // AC14
            currentUser.logInAsOperatorOf(companyB.getId());
            put(rules(45, 120, 60, 5, "50", 30)).then().statusCode(200);

            currentUser.logInAsOperatorOf(companyA.getId());
            given().when().get(RULES).then().body("minTripMinutes", equalTo(30)).body("maxTripMinutes", equalTo(480));
            put(rules(30, 300, 30, 15, "30", 15)).then().statusCode(200);

            currentUser.logInAsOperatorOf(companyB.getId());
            given().when().get(RULES).then().body("maxTripMinutes", equalTo(120)).body("paymentHoldMinutes", equalTo(5));
        }

        @Test
        void refusesAUserWithoutACompany() { // AC14
            currentUser.logInAsTourist(UUID.randomUUID());

            given().when().get(RULES).then().statusCode(403);
            put(rules(30, 480, 30, 15, "30", 15)).then().statusCode(403);
        }

        @Test
        void refusesARequestWithoutAToken() {
            RestAssured.requestSpecification = null;

            given().when().get(RULES).then().statusCode(401);
        }
    }

    // ----- AC8, AC9: a trip's schedule -----

    @Nested
    class TripSchedule {

        @ParameterizedTest(name = "{0} to {1}: {2}")
        @CsvSource({
            "2026-12-02T10:00:00Z, 2026-12-02T10:30:00Z, 201", // the minimum, 30 min
            "2026-12-02T10:00:00Z, 2026-12-02T10:29:00Z, 422", // 29 min
            "2026-12-02T10:00:00Z, 2026-12-02T18:00:00Z, 201", // exactly 8 h
            "2026-12-02T10:00:00Z, 2026-12-02T18:01:00Z, 422", // 8 h 01 min
        })
        void aNewTripMustLastWithinTheCompanysRange(Instant start, Instant end, int status) { // AC8
            Response response = createTrip(start, end);

            response.then().statusCode(status);
            if (status == 422) {
                response.then().body("detail", containsString("duration"));
                assertThat(trips.count()).isZero();
            }
        }

        @Test
        void followsTheCompanysOwnDurations() { // AC7, AC8
            put(rules(60, 120, 30, 15, "30", 15)).then().statusCode(200);

            createTrip(Instant.parse("2026-12-02T10:00:00Z"), Instant.parse("2026-12-02T10:45:00Z"))
                .then().statusCode(422);
            createTrip(Instant.parse("2026-12-02T10:00:00Z"), Instant.parse("2026-12-02T11:00:00Z"))
                .then().statusCode(201);
        }

        @ParameterizedTest(name = "{0} to {1}: {2}")
        @CsvSource({
            "2026-12-02T17:00:00Z, 2026-12-02T19:00:00Z, 201", // ends at closing time
            "2026-12-02T17:00:00Z, 2026-12-02T19:01:00Z, 422", // ends after closing
            "2026-12-02T08:59:00Z, 2026-12-02T10:00:00Z, 422", // starts before opening
        })
        void aNewTripMustBeWithinItsHubsOpeningHours(Instant start, Instant end, int status) { // AC9
            Response response = createTrip(start, end);

            response.then().statusCode(status);
            if (status == 422) {
                response.then().body("detail", containsString("opening hours"));
            }
        }

        @Test
        void aChangedTripIsCheckedToo() { // AC8, AC9 also when the schedule changes
            Trip trip = trip("Lagoon", "2026-12-02T10:00:00Z", "2026-12-02T11:00:00Z", null, null);

            changeTrip(trip, Instant.parse("2026-12-02T18:30:00Z"), Instant.parse("2026-12-02T19:30:00Z"))
                .then().statusCode(422).body("detail", containsString("opening hours"));
            changeTrip(trip, Instant.parse("2026-12-02T10:00:00Z"), Instant.parse("2026-12-02T10:20:00Z"))
                .then().statusCode(422).body("detail", containsString("duration"));
            changeTrip(trip, Instant.parse("2026-12-02T11:00:00Z"), Instant.parse("2026-12-02T12:00:00Z"))
                .then().statusCode(200);
        }

        @Test
        void aHubOpenPastMidnightTakesATripThroughTheNight() { // AC9, BR31
            hub.setOpeningHours(LocalTime.of(18, 0));
            hub.setClosingHours(LocalTime.of(2, 0));
            hubs.save(hub);

            createTrip(Instant.parse("2026-12-02T22:00:00Z"), Instant.parse("2026-12-03T01:00:00Z"))
                .then().statusCode(201);
        }

        @Test
        void aTripAlreadyScheduledIsNotTouchedByNewRules() { // agreed with the PO: rules apply to what comes next
            Trip longTrip = trip("Long", "2026-12-02T10:00:00Z", "2026-12-02T14:00:00Z", null, null);

            put(rules(30, 120, 30, 15, "30", 15)).then().statusCode(200);

            Trip kept = trips.findById(longTrip.getId()).orElseThrow();
            assertThat(kept.getScheduledEnd()).isEqualTo(Instant.parse("2026-12-02T14:00:00Z"));
        }
    }

    // ----- AC3, AC13: hub opening hours -----

    @Nested
    class HubOpeningHours {

        @Test
        void refusesTheSameOpeningAndClosingTime() { // AC3, BR31
            changeHours("10:00", "10:00").then().statusCode(422);

            Hub kept = hubs.findById(hub.getId()).orElseThrow();
            assertThat(kept.getOpeningHours()).isEqualTo(LocalTime.of(9, 0));
            assertThat(kept.getClosingHours()).isEqualTo(LocalTime.of(19, 0));
        }

        @Test
        void acceptsAClosingTimeAfterMidnight() { // BR31 (agreed with the PO: only equal times are refused)
            changeHours("19:00", "02:00").then().statusCode(200)
                .body("openingHours", equalTo("19:00"))
                .body("closingHours", equalTo("02:00"));
        }

        @Test
        void listsTheScheduledTripsLeftOutsideTheNewHours() { // AC13
            Trip evening = trip("Evening", "2026-12-02T18:00:00Z", "2026-12-02T19:00:00Z", null, null);
            trip("Morning", "2026-12-02T10:00:00Z", "2026-12-02T11:00:00Z", null, null);
            Trip cancelled = trip("Called off", "2026-12-02T18:00:00Z", "2026-12-02T19:00:00Z", null, null);
            cancelled.setStatus(tripStatuses.findByStatus(TripState.CANCELLED).orElseThrow());
            trips.save(cancelled);

            changeHours("09:00", "18:30").then().statusCode(200)
                .body("closingHours", equalTo("18:30"))
                .body("scheduledTripsOutsideHours.title", contains("Evening"))
                .body("scheduledTripsOutsideHours[0].id", equalTo(evening.getId().toString()))
                .body("scheduledTripsOutsideHours[0].scheduledStart", equalTo("2026-12-02T18:00:00Z"))
                .body("scheduledTripsOutsideHours[0].scheduledEnd", equalTo("2026-12-02T19:00:00Z"));

            Trip kept = trips.findById(evening.getId()).orElseThrow();
            assertThat(tripStatuses.findById(kept.getStatus().getId()).orElseThrow().getStatus())
                .isEqualTo(TripState.SCHEDULED);
            assertThat(kept.getScheduledEnd()).isEqualTo(Instant.parse("2026-12-02T19:00:00Z"));
        }

        @Test
        void listsNothingWhenEveryTripStillFits() {
            trip("Morning", "2026-12-02T10:00:00Z", "2026-12-02T11:00:00Z", null, null);

            changeHours("08:00", "20:00").then().statusCode(200)
                .body("scheduledTripsOutsideHours", empty());
        }

        @Test
        void refusesAHubOfAnotherCompany() { // AC14
            Hub theirs = hubs.save(TestData.hub(companyB, null));

            given().contentType(ContentType.JSON).body(hubBody(theirs, "10:00", "18:00"))
                .when().put(HUBS + "/" + theirs.getId()).then().statusCode(403);

            assertThat(hubs.findById(theirs.getId()).orElseThrow().getOpeningHours()).isEqualTo(LocalTime.of(9, 0));
        }
    }

    // ----- AC11: turnaround gap (BR8) and minimum energy level (BR7) on assignment -----

    @Nested
    class Assignment {

        private Vehicle boat;
        private Driver driver;

        @BeforeEach
        void setUpFleet() {
            boat = vehicle("BOAT-01", EnergyType.ELECTRIC, "80");
            driver = drivers.save(TestData.driverWithUniqueLicence(companyA));
            // Busy from 10:00 to 11:00
            trip("Busy", "2026-12-02T10:00:00Z", "2026-12-02T11:00:00Z", boat, driver);
        }

        @ParameterizedTest(name = "next trip at {0}: {1}")
        @CsvSource({
            "2026-12-02T11:10:00Z, 422", // 10 min after: less than the 15 min gap
            "2026-12-02T11:15:00Z, 200", // exactly the gap
            "2026-12-02T09:10:00Z, 422", // ends 09:50, 10 min before the busy trip
            "2026-12-02T09:05:00Z, 200", // ends 09:45, exactly the gap before it
        })
        void theVehicleNeedsTheTurnaroundGapBetweenTrips(Instant start, int status) { // BR8
            Trip next = trip("Next", start.toString(), start.plus(40, ChronoUnit.MINUTES).toString(), null, null);

            assign(next, boat.getId(), null).then().statusCode(status);
        }

        @Test
        void theDriverNeedsTheGapToo() { // BR8
            Trip next = trip("Next", "2026-12-02T11:05:00Z", "2026-12-02T12:00:00Z", null, null);

            assign(next, null, driver.getId()).then().statusCode(422);
        }

        @Test
        void followsTheCompanysGap() { // AC11: a gap of 20 min
            put(rules(30, 480, 30, 15, "30", 20)).then().statusCode(200);
            Trip next = trip("Next", "2026-12-02T11:15:00Z", "2026-12-02T12:00:00Z", null, null);

            assign(next, boat.getId(), null).then().statusCode(422);
        }

        @Test
        void theAssignableVehiclesLeaveOutThoseWithoutTheGap() { // BR8
            Trip next = trip("Next", "2026-12-02T11:05:00Z", "2026-12-02T12:00:00Z", null, null);

            given().when().get(TRIPS + "/" + next.getId() + "/assignable-vehicles").then().statusCode(200)
                .body("code", empty());
        }

        @Test
        void anElectricVehicleBelowTheDefaultMinimumIsRefused() { // AC1, BR7: 30% by default
            Vehicle low = vehicle("LOW-01", EnergyType.ELECTRIC, "25");
            Trip next = trip("Next", "2026-12-02T14:00:00Z", "2026-12-02T15:00:00Z", null, null);

            assign(next, low.getId(), null).then().statusCode(422)
                .body("detail", containsString("energy level is too low"));
        }

        @Test
        void followsTheCompanysMinimumEnergyLevel() { // AC11, BR7
            Vehicle low = vehicle("LOW-01", EnergyType.ELECTRIC, "25");
            Trip next = trip("Next", "2026-12-02T14:00:00Z", "2026-12-02T15:00:00Z", null, null);
            put(rules(30, 480, 30, 15, "20", 15)).then().statusCode(200);

            assign(next, low.getId(), null).then().statusCode(200);
        }

        @Test
        void aFuelVehicleIsNotHeldToTheMinimum() { // BR7: only battery vehicles
            Vehicle diesel = vehicle("DSL-01", EnergyType.DIESEL, "5");
            Trip next = trip("Next", "2026-12-02T14:00:00Z", "2026-12-02T15:00:00Z", null, null);

            assign(next, diesel.getId(), null).then().statusCode(200);
        }
    }

    // ----- helpers -----

    private static Map<String, Object> rules(int minTrip, int maxTrip, int cutoff, int hold, String energy, int gap) {
        Map<String, Object> rules = new HashMap<>();
        rules.put("minTripMinutes", minTrip);
        rules.put("maxTripMinutes", maxTrip);
        rules.put("bookingCutoffMinutes", cutoff);
        rules.put("paymentHoldMinutes", hold);
        rules.put("minEnergyLevel", new BigDecimal(energy));
        rules.put("turnaroundGapMinutes", gap);
        return rules;
    }

    private static Response put(Map<String, Object> rules) {
        return given().contentType(ContentType.JSON).body(rules).when().put(RULES);
    }

    private Response createTrip(Instant start, Instant end) {
        return given().contentType(ContentType.JSON).body(tripBody(start, end)).when().post(TRIPS);
    }

    private Response changeTrip(Trip trip, Instant start, Instant end) {
        return given().contentType(ContentType.JSON).body(tripBody(start, end))
            .when().put(TRIPS + "/" + trip.getId());
    }

    private Map<String, Object> tripBody(Instant start, Instant end) {
        Map<String, Object> body = new HashMap<>();
        body.put("title", "Ria by boat");
        body.put("hubId", hub.getId());
        body.put("route", List.of(
            Map.of("name", "Canal Central", "latitude", 40.6411, "longitude", -8.6536),
            Map.of("name", "Costa Nova", "latitude", 40.6119, "longitude", -8.7517)));
        body.put("scheduledStart", start.toString());
        body.put("scheduledEnd", end.toString());
        body.put("capacity", 10);
        body.put("pricePerSeat", new BigDecimal("15.00"));
        return body;
    }

    private Response changeHours(String opening, String closing) {
        return given().contentType(ContentType.JSON).body(hubBody(hub, opening, closing))
            .when().put(HUBS + "/" + hub.getId());
    }

    private static Map<String, Object> hubBody(Hub hub, String opening, String closing) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", hub.getName());
        body.put("address", hub.getAddress());
        body.put("latitude", hub.getLatitude());
        body.put("longitude", hub.getLongitude());
        body.put("maxVehicles", hub.getMaxVehicles());
        body.put("openingHours", opening);
        body.put("closingHours", closing);
        return body;
    }

    private static Response assign(Trip trip, UUID vehicleId, UUID driverId) {
        Map<String, Object> body = new HashMap<>();
        body.put("vehicleId", vehicleId);
        body.put("driverId", driverId);
        return given().contentType(ContentType.JSON).body(body)
            .when().put(TRIPS + "/" + trip.getId() + "/assignment");
    }

    private Vehicle vehicle(String code, EnergyType energyType, String energyLevel) {
        Vehicle vehicle = TestData.vehicle(companyA, hub);
        vehicle.setCode(code);
        vehicle.setEnergyType(energyType);
        vehicle.setEnergyLevel(new BigDecimal(energyLevel));
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.AVAILABLE).orElseThrow());
        return vehicles.save(vehicle);
    }

    /** A scheduled trip of 10 seats from the hub; a null vehicle or driver is not assigned. */
    private Trip trip(String title, String start, String end, Vehicle vehicle, Driver driver) {
        Trip trip = TestData.trip(companyA, hub, vehicle);
        trip.setTitle(title);
        trip.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
                + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        trip.setScheduledStart(Instant.parse(start));
        trip.setScheduledEnd(Instant.parse(end));
        trip.setCapacity(10);
        trip.setDriver(driver);
        trip.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        return trips.save(trip);
    }
}
