package ua.tqs.joyride.integration.api.operator;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.notNullValue;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.support.TestCurrentUserConfiguration;
import ua.tqs.joyride.support.TestCurrentUserProvider;

/**
 * REST API of creating pre-planned trips (SCRUM-54): {@code /api/v1/company/trips}, the trips of the operator's company
 * (BR3). A new trip is SCHEDULED, without vehicle or driver. "Now" is 2026-12-01 09:00 UTC.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class,
    CompanyTripControllerIT.FixedClock.class})
class CompanyTripControllerIT {

    private static final String TRIPS = "/api/v1/company/trips";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final String START = "2026-12-02T16:00:00Z";
    private static final String END = "2026-12-02T17:30:00Z";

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
    private CompanyRepository companies;

    @Autowired
    private HubRepository hubs;

    @Autowired
    private TripRepository trips;

    private Company companyA;
    private Company companyB;
    private Hub hubA;
    private Hub hubB;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.requestSpecification = new RequestSpecBuilder()
            .addHeader("Authorization", "Bearer " + TestCurrentUserProvider.BEARER_TOKEN).build();
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        hubA = hub(companyA, "Aveiro Hub");
        // Open until 02:00 (after midnight, BR31), so every trip of these tests fits its opening hours (SCRUM-70 AC9)
        hubA.setOpeningHours(LocalTime.of(8, 0));
        hubA.setClosingHours(LocalTime.of(2, 0));
        hubA = hubs.save(hubA);
        hubB = hub(companyB, "Porto Hub");
        currentUser.logInAsOperatorOf(companyA.getId());
    }

    @AfterEach
    void tearDown() {
        RestAssured.reset();
        currentUser.logOut();
        trips.deleteAllInBatch();
        hubs.deleteAllInBatch();
        companies.deleteAllInBatch();
    }

    // ----- AC1: create a trip -----

    @Test
    void createsAScheduledTripInTheOperatorsCompany() { // AC1, AC2
        Response response = create(trip());
        String id = response.then().statusCode(201)
                .body("id", notNullValue())
                .body("title", equalTo("Ria at sunset"))
                .body("hubId", equalTo(hubA.getId().toString()))
                .body("hubName", equalTo("Aveiro Hub"))
                .body("route.name", contains("Canal Central", "Costa Nova"))
                .body("route[0].latitude", equalTo(40.6411f))
                .body("route[0].longitude", equalTo(-8.6536f))
                .body("scheduledStart", equalTo(START))
                .body("scheduledEnd", equalTo(END))
                .body("durationMinutes", equalTo(90))
                .body("capacity", equalTo(20))
                .body("pricePerSeat", equalTo(15.0f))
                .body("state", equalTo("SCHEDULED"))
                .body("vehicleId", nullValue())
                .body("driverId", nullValue())
                .body("visibleToTourists", equalTo(false))
            .extract().path("id");

        assertThat(response.header("Location")).endsWith(TRIPS + "/" + id);
        Trip saved = trips.findById(UUID.fromString(id)).orElseThrow();
        assertThat(saved.getCompany().getId()).isEqualTo(companyA.getId());
        assertThat(saved.getHub().getId()).isEqualTo(hubA.getId());
        assertThat(saved.getVehicle()).isNull();
        assertThat(saved.getDriver()).isNull();
    }

    @Test
    void aCreatedTripAppearsInItsCompanysListWithTheStateScheduled() { // AC1, BR3
        create(trip()).then().statusCode(201);

        given().when().get(TRIPS)
            .then().statusCode(200)
                .body("title", contains("Ria at sunset"))
                .body("state", contains("SCHEDULED"));

        currentUser.logInAsOperatorOf(companyB.getId());
        given().when().get(TRIPS)
            .then().statusCode(200).body("size()", equalTo(0));
    }

    @Test
    void listsTheTripsSoonestFirst() {
        Map<String, Object> later = trip();
        later.put("title", "Later");
        later.put("scheduledStart", "2026-12-03T10:00:00Z");
        later.put("scheduledEnd", "2026-12-03T11:00:00Z");
        create(later).then().statusCode(201);
        create(trip()).then().statusCode(201);

        given().when().get(TRIPS)
            .then().statusCode(200).body("title", contains("Ria at sunset", "Later"));
    }

    @Test
    void storesTheRouteStopsInOrder() {
        Map<String, Object> body = trip();
        body.put("route", List.of(stop("Canal Central", 40.6411, -8.6536), stop("Barra lighthouse", 40.6429, -8.7477),
                stop("Costa Nova", 40.6119, -8.7517)));
        String id = create(body).then().statusCode(201).extract().path("id");

        given().when().get(TRIPS + "/" + id)
            .then().statusCode(200)
                .body("route.name", contains("Canal Central", "Barra lighthouse", "Costa Nova"));
    }

    @Test
    void trimsTheTitleAndTheStopNames() {
        Map<String, Object> body = trip();
        body.put("title", "  Ria at sunset ");
        body.put("route", List.of(stop(" Canal Central ", 40.6411, -8.6536), stop("Costa Nova  ", 40.6119, -8.7517)));

        create(body).then().statusCode(201)
            .body("title", equalTo("Ria at sunset"))
            .body("route.name", contains("Canal Central", "Costa Nova"));
    }

    // ----- AC2: duration -----

    @ParameterizedTest
    @CsvSource({"2026-12-02T16:00:00Z, 2026-12-02T16:45:00Z, 45", "2026-12-02T16:00:00Z, 2026-12-02T19:00:00Z, 180",
        "2026-12-02T23:30:00Z, 2026-12-03T00:30:00Z, 60"})
    void theDurationIsTheTimeBetweenStartAndEnd(String start, String end, int minutes) { // AC2
        Map<String, Object> body = trip();
        body.put("scheduledStart", start);
        body.put("scheduledEnd", end);
        String id = create(body).then().statusCode(201).body("durationMinutes", equalTo(minutes)).extract().path("id");

        given().when().get(TRIPS + "/" + id).then().body("durationMinutes", equalTo(minutes));
    }

    // ----- AC4: only the operator's hubs -----

    @Test
    void refusesAHubOfAnotherCompany() { // AC4, BR3
        Map<String, Object> body = trip();
        body.put("hubId", hubB.getId().toString());

        create(body).then().statusCode(403).contentType(PROBLEM_JSON);
        assertThat(trips.count()).isZero();
    }

    @Test
    void refusesAHubThatDoesNotExist() { // AC4
        Map<String, Object> body = trip();
        body.put("hubId", UUID.randomUUID().toString());

        create(body).then().statusCode(404).contentType(PROBLEM_JSON);
        assertThat(trips.count()).isZero();
    }

    @Test
    void refusesToShowATripOfAnotherCompany() { // BR3
        String id = create(trip()).then().statusCode(201).extract().path("id");
        currentUser.logInAsOperatorOf(companyB.getId());

        given().when().get(TRIPS + "/" + id)
            .then().statusCode(403).contentType(PROBLEM_JSON).body("title", equalTo("Access denied"));
    }

    @Test
    void aTripThatDoesNotExistIsNotFound() {
        given().when().get(TRIPS + "/" + UUID.randomUUID())
            .then().statusCode(404).contentType(PROBLEM_JSON);
    }

    // ----- AC5: schedule -----

    @ParameterizedTest
    @CsvSource({
        "2026-12-02T16:00:00Z, 2026-12-02T15:00:00Z", // the end before the start
        "2026-12-02T16:00:00Z, 2026-12-02T16:00:00Z", // the end at the start
        "2026-12-01T08:59:00Z, 2026-12-01T10:00:00Z", // the start in the past
    })
    void refusesAnInvalidScheduleAndExplainsIt(String start, String end) { // AC5
        Map<String, Object> body = trip();
        body.put("scheduledStart", start);
        body.put("scheduledEnd", end);

        create(body).then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("scheduled"));
        assertThat(trips.count()).isZero();
    }

    // ----- AC6: capacity and price -----

    @ParameterizedTest
    @CsvSource({"capacity, 0", "capacity, -1", "pricePerSeat, 0", "pricePerSeat, -5.00", "pricePerSeat, 10.999"})
    void refusesAnInvalidCapacityOrPriceAndNamesTheField(String field, String value) { // AC6
        Map<String, Object> body = trip();
        body.put(field, new BigDecimal(value));

        create(body).then().statusCode(400).contentType(PROBLEM_JSON)
            .body("errors", hasKey(field));
        assertThat(trips.count()).isZero();
    }

    // ----- AC7: route -----

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void refusesARouteWithoutADepartureAndAnArrivalPoint(int stops) { // AC7
        Map<String, Object> body = trip();
        List<Map<String, Object>> route = new ArrayList<>();
        for (int i = 0; i < stops; i++) {
            route.add(stop("Canal Central", 40.6411, -8.6536));
        }
        body.put("route", route);

        create(body).then().statusCode(400).contentType(PROBLEM_JSON)
            .body("errors.route", containsString("departure point and an arrival point"));
        assertThat(trips.count()).isZero();
    }

    @Test
    void refusesAStopWithoutANameOrWithCoordinatesOffTheMap() { // AC7
        Map<String, Object> body = trip();
        body.put("route", List.of(stop(" ", 40.6411, -8.6536), stop("Costa Nova", 91, -8.7517)));

        create(body).then().statusCode(400).contentType(PROBLEM_JSON)
            .body("errors", hasKey("route[0].name"))
            .body("errors", hasKey("route[1].latitude"));
        assertThat(trips.count()).isZero();
    }

    // ----- AC8: required fields -----

    @ParameterizedTest
    @ValueSource(strings = {"title", "hubId", "route", "scheduledStart", "scheduledEnd", "capacity", "pricePerSeat"})
    void refusesATripWithoutARequiredFieldAndNamesIt(String field) { // AC8
        Map<String, Object> body = trip();
        body.remove(field);

        create(body).then().statusCode(400).contentType(PROBLEM_JSON)
            .body("errors", hasKey(field));
        assertThat(trips.count()).isZero();
    }

    @Test
    void refusesABlankTitle() { // AC8
        Map<String, Object> body = trip();
        body.put("title", "   ");

        create(body).then().statusCode(400).body("errors", hasKey("title"));
    }

    @Test
    void refusesARequestWithoutALoggedInUser() {
        currentUser.logOut();

        given().when().get(TRIPS).then().statusCode(401).contentType(PROBLEM_JSON);
        create(trip()).then().statusCode(401);
        assertThat(trips.count()).isZero();
    }

    private static Response create(Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().post(TRIPS);
    }

    /** A valid trip from the Aveiro hub, along the Ria, tomorrow from 16:00 to 17:30 UTC. */
    private Map<String, Object> trip() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "Ria at sunset");
        body.put("hubId", hubA.getId().toString());
        body.put("route", List.of(stop("Canal Central", 40.6411, -8.6536), stop("Costa Nova", 40.6119, -8.7517)));
        body.put("scheduledStart", START);
        body.put("scheduledEnd", END);
        body.put("capacity", 20);
        body.put("pricePerSeat", 15.00);
        return body;
    }

    private static Map<String, Object> stop(String name, double latitude, double longitude) {
        Map<String, Object> stop = new LinkedHashMap<>();
        stop.put("name", name);
        stop.put("latitude", latitude);
        stop.put("longitude", longitude);
        return stop;
    }

    private Hub hub(Company company, String name) {
        Hub hub = TestData.hub(company, null);
        hub.setName(name);
        return hubs.save(hub);
    }
}
