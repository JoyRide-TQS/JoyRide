package ua.tqs.joyride.integration.api.operator;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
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
import org.springframework.test.util.ReflectionTestUtils;

import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.Notification;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.NotificationRepository;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.support.TestCurrentUserConfiguration;
import ua.tqs.joyride.support.TestCurrentUserProvider;

/**
 * REST API of starting, ending and correcting the times of a trip by hand (SCRUM-57):
 * {@code PUT /api/v1/company/trips/{id}/state} with IN_PROGRESS or COMPLETED and the time, and
 * {@code PUT /api/v1/company/trips/{id}/actual-times}, with real trips, vehicles, drivers, bookings and notifications
 * in PostgreSQL. "Now" is 2026-12-02 16:30 UTC; the trip "Ria at sunset" is scheduled that day from 16:00 to 17:30.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class,
    TripProgressControllerIT.FixedClock.class})
@SuppressWarnings("java:S1192") // the same instants and texts in several requests read better inline
class TripProgressControllerIT {

    private static final String TRIPS = "/api/v1/company/trips";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final Instant NOW = Instant.parse("2026-12-02T16:30:00Z");
    private static final Instant START = Instant.parse("2026-12-02T16:00:00Z");
    private static final Instant END = Instant.parse("2026-12-02T17:30:00Z");
    private static final Instant STARTED = Instant.parse("2026-12-02T16:05:00Z");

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

    @Autowired
    private UserRepository users;

    @Autowired
    private TouristRepository tourists;

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private BookingStatusRepository bookingStatuses;

    @Autowired
    private NotificationRepository notifications;

    private Company companyA;
    private Company companyB;
    private Hub hubA;
    private Trip trip;
    private Vehicle vehicle;
    private Driver driver;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.requestSpecification = new RequestSpecBuilder()
            .addHeader("Authorization", "Bearer " + TestCurrentUserProvider.BEARER_TOKEN).build();
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        hubA = hubs.save(TestData.hub(companyA, null));
        vehicle = vehicle("BUS-01", VehicleState.RESERVED);
        driver = driver("Ana", "Sample", "AV-000001");
        trip = trip("Ria at sunset", START, END, TripState.SCHEDULED, vehicle, driver);
        currentUser.logInAsOperatorOf(companyA.getId());
    }

    @AfterEach
    void tearDown() {
        RestAssured.reset();
        currentUser.logOut();
        // Children before parents, for the foreign keys
        for (String table : List.of("notification", "booking", "trip", "vehicle", "driver", "hub", "tourist",
                "users", "company")) {
            jdbc.update("delete from " + table);
        }
    }

    // ----- AC1: start a trip -----

    @Test
    void startsTheTripAndPutsItsVehicleInUse() { // AC1, BR5
        changeState(trip, "IN_PROGRESS", "2026-12-02T16:05:00Z").then().statusCode(200)
            .body("state", equalTo("IN_PROGRESS"))
            .body("actualStart", notNullValue())
            .body("actualEnd", nullValue());

        Trip saved = reload(trip);
        assertThat(stateOf(saved)).isEqualTo(TripState.IN_PROGRESS);
        assertThat(saved.getActualStart()).isEqualTo(STARTED);
        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.IN_USE);
    }

    @Test
    void startsTheTripAtTheCurrentTime() { // AC1
        changeState(trip, "IN_PROGRESS", NOW.toString()).then().statusCode(200);

        assertThat(reload(trip).getActualStart()).isEqualTo(NOW);
    }

    @Test
    void startingExpiresTheUnpaidBookingsAndKeepsThePaidOnes() { // agreed with the PO
        Tourist tourist = tourist();
        Booking unpaid = booking(trip, tourist, BookingState.PENDING_PAYMENT);
        Booking paid = booking(trip, tourist, BookingState.CONFIRMED);

        changeState(trip, "IN_PROGRESS", "2026-12-02T16:05:00Z").then().statusCode(200);

        assertThat(stateOf(unpaid)).isEqualTo(BookingState.EXPIRED);
        assertThat(stateOf(paid)).isEqualTo(BookingState.CONFIRMED);
    }

    @Test
    void refusesToStartInTheFuture() { // AC1: the current time or a past time
        changeState(trip, "IN_PROGRESS", "2026-12-02T16:31:00Z").then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("cannot be in the future"));

        assertStillScheduled(trip);
        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void refusesToStartBeforeTheScheduledStart() { // agreed with the PO
        changeState(trip, "IN_PROGRESS", "2026-12-02T15:59:00Z").then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("before the scheduled start"));

        assertStillScheduled(trip);
    }

    @Test
    void refusesToStartWithoutATime() {
        given().contentType(ContentType.JSON).body(Map.of("state", "IN_PROGRESS"))
            .when().put(TRIPS + "/" + trip.getId() + "/state")
            .then().statusCode(422).contentType(PROBLEM_JSON);

        assertStillScheduled(trip);
    }

    @Test
    void refusesToStartATripWithoutAVehicleAndADriver() { // AC1: the trip has a vehicle and a driver
        Trip bare = trip("Canal walk", START, END, TripState.SCHEDULED, null, null);

        changeState(bare, "IN_PROGRESS", "2026-12-02T16:05:00Z").then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("vehicle and a driver"));

        assertStillScheduled(bare);
    }

    @Test
    void refusesToStartWhenTheDriverIsOnAnotherTripInProgress() { // agreed with the PO
        Trip other = trip("Evening canal", Instant.parse("2026-12-02T15:00:00Z"),
                Instant.parse("2026-12-02T15:50:00Z"), TripState.IN_PROGRESS, vehicle("BUS-02", VehicleState.IN_USE),
                driver);

        changeState(trip, "IN_PROGRESS", "2026-12-02T16:05:00Z").then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("Ana Sample"));

        assertStillScheduled(trip);
        assertThat(stateOf(reload(other))).isEqualTo(TripState.IN_PROGRESS);
    }

    @Test
    void refusesToStartWhenTheVehicleIsInUse() { // agreed with the PO
        setState(vehicle, VehicleState.IN_USE);

        changeState(trip, "IN_PROGRESS", "2026-12-02T16:05:00Z").then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("BUS-01"));

        assertStillScheduled(trip);
    }

    // ----- AC2: end a trip -----

    @Test
    void endsTheTripAndFreesItsVehicle() { // AC2, BR5
        startedAt(trip, STARTED);

        changeState(trip, "COMPLETED", "2026-12-02T16:25:00Z").then().statusCode(200)
            .body("state", equalTo("COMPLETED"))
            .body("actualStart", notNullValue())
            .body("actualEnd", notNullValue());

        Trip saved = reload(trip);
        assertThat(stateOf(saved)).isEqualTo(TripState.COMPLETED);
        assertThat(saved.getActualStart()).isEqualTo(STARTED);
        assertThat(saved.getActualEnd()).isEqualTo(Instant.parse("2026-12-02T16:25:00Z"));
        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void endingKeepsTheVehicleReservedForItsOtherScheduledTrips() { // agreed with the PO, as in SCRUM-56
        startedAt(trip, STARTED);
        trip("Evening canal", Instant.parse("2026-12-02T19:00:00Z"), Instant.parse("2026-12-02T20:00:00Z"),
                TripState.SCHEDULED, vehicle, driver("Rui", "Sample", "AV-000002"));

        changeState(trip, "COMPLETED", NOW.toString()).then().statusCode(200);

        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void endingMakesTheDriverAssignableToOtherTrips() { // AC2
        startedAt(trip, STARTED);
        Trip overlapping = trip("Evening canal", Instant.parse("2026-12-02T17:00:00Z"),
                Instant.parse("2026-12-02T18:00:00Z"), TripState.SCHEDULED, null, null);
        assertThat(assignableDriverIds(overlapping)).doesNotContain(driver.getId().toString());

        changeState(trip, "COMPLETED", "2026-12-02T16:25:00Z").then().statusCode(200);

        assertThat(assignableDriverIds(overlapping)).contains(driver.getId().toString());
    }

    @Test
    void endingCompletesThePaidBookings() { // agreed with the PO
        startedAt(trip, STARTED);
        Booking paid = booking(trip, tourist(), BookingState.CONFIRMED);

        changeState(trip, "COMPLETED", NOW.toString()).then().statusCode(200);

        assertThat(stateOf(paid)).isEqualTo(BookingState.COMPLETED);
    }

    @Test
    void refusesToEndInTheFuture() { // AC2: the current time or a past time
        startedAt(trip, STARTED);

        changeState(trip, "COMPLETED", "2026-12-02T16:31:00Z").then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("cannot be in the future"));

        Trip saved = reload(trip);
        assertThat(stateOf(saved)).isEqualTo(TripState.IN_PROGRESS);
        assertThat(saved.getActualEnd()).isNull();
        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.IN_USE);
    }

    @Test
    void refusesToEndBeforeTheActualStart() {
        startedAt(trip, STARTED);

        changeState(trip, "COMPLETED", "2026-12-02T16:04:00Z").then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("after the actual start"));

        assertThat(reload(trip).getActualEnd()).isNull();
    }

    @Test
    void refusesToEndATripThatIsNotInProgress() {
        changeState(trip, "COMPLETED", NOW.toString()).then().statusCode(422).contentType(PROBLEM_JSON);

        assertStillScheduled(trip);
    }

    // ----- AC3: correct the start of a trip in progress -----

    @Test
    void correctsTheStartOfATripInProgress() { // AC3
        startedAt(trip, STARTED);

        correct(trip, "2026-12-02T16:02:00Z", null).then().statusCode(200)
            .body("state", equalTo("IN_PROGRESS"));

        Trip saved = reload(trip);
        assertThat(saved.getActualStart()).isEqualTo(Instant.parse("2026-12-02T16:02:00Z"));
        assertThat(stateOf(saved)).isEqualTo(TripState.IN_PROGRESS);
    }

    @Test
    void refusesAnEndOnATripInProgress() { // agreed with the PO: end the trip instead
        startedAt(trip, STARTED);

        correct(trip, null, "2026-12-02T16:20:00Z").then().statusCode(422).contentType(PROBLEM_JSON);

        assertTimes(trip, STARTED, null);
        assertThat(stateOf(reload(trip))).isEqualTo(TripState.IN_PROGRESS);
    }

    // ----- AC4: correct a completed trip -----

    @Test
    void correctsTheStartAndTheEndOfACompletedTrip() { // AC4
        Trip morning = completed("Morning canal", "2026-12-02T10:05:00Z", "2026-12-02T11:35:00Z");

        correct(morning, "2026-12-02T10:10:00Z", "2026-12-02T11:40:00Z").then().statusCode(200)
            .body("state", equalTo("COMPLETED"));

        assertTimes(morning, Instant.parse("2026-12-02T10:10:00Z"), Instant.parse("2026-12-02T11:40:00Z"));
        assertThat(stateOf(reload(morning))).isEqualTo(TripState.COMPLETED);
    }

    @Test
    void correctsOnlyTheEndOfACompletedTrip() { // AC4
        Trip morning = completed("Morning canal", "2026-12-02T10:05:00Z", "2026-12-02T11:35:00Z");

        correct(morning, null, "2026-12-02T11:50:00Z").then().statusCode(200);

        assertTimes(morning, Instant.parse("2026-12-02T10:05:00Z"), Instant.parse("2026-12-02T11:50:00Z"));
    }

    @Test
    void tellsTheTouristsWhoBookedOfTheCorrectedTimes() { // agreed with the PO
        Trip morning = completed("Morning canal", "2026-12-02T10:05:00Z", "2026-12-02T11:35:00Z");
        Tourist tourist = tourist();
        booking(morning, tourist, BookingState.COMPLETED);

        correct(morning, "2026-12-02T10:10:00Z", null).then().statusCode(200);

        List<Notification> received = notifications.findByUserIdOrderByCreatedAtDesc(tourist.getUserId());
        assertThat(received).singleElement().satisfies(notification -> {
            assertThat(notification.getType()).isEqualTo(NotificationType.TRIP_TIMES_CORRECTED);
            assertThat(notification.getMessage()).contains("Morning canal", "corrected");
        });
    }

    // ----- AC5: never in the future -----

    @Test
    void refusesAStartInTheFutureOnATripInProgress() { // AC5
        startedAt(trip, STARTED);

        correct(trip, "2026-12-02T16:31:00Z", null).then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("cannot be in the future"));

        assertTimes(trip, STARTED, null);
    }

    @Test
    void refusesAnEndInTheFutureOnACompletedTrip() { // AC5
        Trip morning = completed("Morning canal", "2026-12-02T10:05:00Z", "2026-12-02T11:35:00Z");

        correct(morning, null, "2026-12-02T16:31:00Z").then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("cannot be in the future"));

        assertTimes(morning, Instant.parse("2026-12-02T10:05:00Z"), Instant.parse("2026-12-02T11:35:00Z"));
    }

    // ----- AC6: the correction period -----

    @Test
    void refusesACorrectionMoreThanTwentyFourHoursAfterTheEnd() { // AC6
        Trip yesterday = completed("Yesterday's canal", "2026-12-01T10:05:00Z", "2026-12-01T11:35:00Z");

        correct(yesterday, "2026-12-01T10:10:00Z", null).then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("correction period has ended"));

        assertTimes(yesterday, Instant.parse("2026-12-01T10:05:00Z"), Instant.parse("2026-12-01T11:35:00Z"));
    }

    // ----- AC7: scheduled and cancelled trips -----

    @ParameterizedTest
    @EnumSource(value = TripState.class, names = {"SCHEDULED", "CANCELLED"})
    void refusesToCorrectAScheduledOrCancelledTrip(TripState state) { // AC7
        Trip target = trip("Canal walk", START, END, state, null, null);

        correct(target, "2026-12-02T16:05:00Z", null).then().statusCode(422).contentType(PROBLEM_JSON);

        assertThat(stateOf(reload(target))).isEqualTo(state);
        assertTimes(target, null, null);
    }

    // ----- AC8: another company's trips (BR3) -----

    @Test
    void refusesToStartEndOrCorrectATripOfAnotherCompany() { // AC8, BR3
        Trip running = trip("Evening canal", START, END, TripState.IN_PROGRESS, null, null);
        startedAt(running, STARTED);
        currentUser.logInAsOperatorOf(companyB.getId());

        changeState(trip, "IN_PROGRESS", "2026-12-02T16:05:00Z").then().statusCode(403).contentType(PROBLEM_JSON);
        changeState(running, "COMPLETED", NOW.toString()).then().statusCode(403).contentType(PROBLEM_JSON);
        correct(running, "2026-12-02T16:02:00Z", null).then().statusCode(403).contentType(PROBLEM_JSON);

        assertStillScheduled(trip);
        assertThat(stateOf(reload(running))).isEqualTo(TripState.IN_PROGRESS);
        assertTimes(running, STARTED, null);
    }

    @Test
    void aTripThatDoesNotExistIsNotFound() {
        Trip missing = new Trip();
        ReflectionTestUtils.setField(missing, "id", UUID.randomUUID());

        changeState(missing, "IN_PROGRESS", NOW.toString()).then().statusCode(404);
        correct(missing, "2026-12-02T16:02:00Z", null).then().statusCode(404);
    }

    // ----- Review: the trip, its vehicle and its driver are locked, so concurrent starts can't share them -----

    @Test
    void twoTripsWithTheSameVehicleCannotStartAtTheSameTime() throws Exception {
        Trip other = trip("Canal walk", START, END, TripState.SCHEDULED, vehicle, driver("Rui", "Sample", "AV-000002"));

        List<Integer> statuses = startAtTheSameTime(trip, other);

        assertThat(statuses).containsExactlyInAnyOrder(200, 422);
        assertThat(List.of(stateOf(reload(trip)), stateOf(reload(other))))
            .containsExactlyInAnyOrder(TripState.IN_PROGRESS, TripState.SCHEDULED);
        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.IN_USE);
    }

    @Test
    void twoTripsWithTheSameDriverCannotStartAtTheSameTime() throws Exception {
        Trip other = trip("Canal walk", START, END, TripState.SCHEDULED, vehicle("BUS-02", VehicleState.RESERVED),
                driver);

        List<Integer> statuses = startAtTheSameTime(trip, other);

        assertThat(statuses).containsExactlyInAnyOrder(200, 422);
        assertThat(List.of(stateOf(reload(trip)), stateOf(reload(other))))
            .containsExactlyInAnyOrder(TripState.IN_PROGRESS, TripState.SCHEDULED);
    }

    // ----- Review: a trip that reached its state some other way may lack a time; a reason, not a server error -----

    @Test
    void refusesToEndATripInProgressWithoutAnActualStart() {
        startedAt(trip, STARTED);
        Trip saved = reload(trip);
        saved.setActualStart(null);
        trips.save(saved);

        changeState(trip, "COMPLETED", NOW.toString()).then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", equalTo("The trip has no actual start recorded: give its actual start first."));

        assertThat(stateOf(reload(trip))).isEqualTo(TripState.IN_PROGRESS);
        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.IN_USE);
    }

    @Test
    void refusesToCorrectACompletedTripWithoutAnActualEnd() {
        Trip done = completed("Canal walk", "2026-12-02T15:00:00Z", "2026-12-02T15:50:00Z");
        done.setActualEnd(null);
        trips.save(done);

        correct(done, "2026-12-02T15:05:00Z", null).then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", equalTo("The trip has no actual end recorded, so its times can't be corrected."));

        assertThat(reload(done).getActualStart()).isEqualTo(Instant.parse("2026-12-02T15:00:00Z"));
    }

    // ----- Requests -----

    /** Both trips are started at once, from two threads; the HTTP status of each request. */
    private static List<Integer> startAtTheSameTime(Trip first, Trip second) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Integer>> results = new ArrayList<>();
            for (Trip target : List.of(first, second)) {
                results.add(pool.submit(() -> {
                    go.await();
                    return changeState(target, "IN_PROGRESS", STARTED.toString()).statusCode();
                }));
            }
            go.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get(30, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    private static Response changeState(Trip target, String state, String at) {
        return given().contentType(ContentType.JSON).body(Map.of("state", state, "at", at))
            .when().put(TRIPS + "/" + target.getId() + "/state");
    }

    private static Response correct(Trip target, String actualStart, String actualEnd) {
        Map<String, Object> body = new HashMap<>();
        body.put("actualStart", actualStart);
        body.put("actualEnd", actualEnd);
        return given().contentType(ContentType.JSON).body(body)
            .when().put(TRIPS + "/" + target.getId() + "/actual-times");
    }

    private static List<String> assignableDriverIds(Trip target) {
        return given().when().get(TRIPS + "/" + target.getId() + "/assignable-drivers")
            .then().statusCode(200).extract().jsonPath().getList("id", String.class);
    }

    // ----- Data -----

    private Trip trip(String title, Instant start, Instant end, TripState state, Vehicle assignedVehicle,
            Driver assignedDriver) {
        Trip created = TestData.trip(companyA, hubA, assignedVehicle);
        created.setTitle(title);
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
                + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setScheduledStart(start);
        created.setScheduledEnd(end);
        created.setCapacity(20);
        created.setPrice(new BigDecimal("15.00"));
        created.setDriver(assignedDriver);
        created.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        return trips.save(created);
    }

    /** The trip already started at this time: IN_PROGRESS, its vehicle (if any) IN_USE. */
    private void startedAt(Trip target, Instant startedAt) {
        Trip saved = reload(target);
        saved.setStatus(tripStatuses.findByStatus(TripState.IN_PROGRESS).orElseThrow());
        saved.setActualStart(startedAt);
        trips.save(saved);
        if (saved.getVehicle() != null) {
            setState(saved.getVehicle(), VehicleState.IN_USE);
        }
    }

    /** A completed trip of company A, without vehicle or driver, that ran at these times. */
    private Trip completed(String title, String startedAt, String endedAt) {
        Instant started = Instant.parse(startedAt);
        Instant ended = Instant.parse(endedAt);
        Trip created = trip(title, started.minusSeconds(300), ended.minusSeconds(300), TripState.COMPLETED, null,
                null);
        created.setActualStart(started);
        created.setActualEnd(ended);
        return trips.save(created);
    }

    private Vehicle vehicle(String code, VehicleState state) {
        Vehicle created = TestData.vehicle(companyA, hubA);
        created.setCode(code);
        created.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        created.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        return vehicles.save(created);
    }

    private void setState(Vehicle target, VehicleState state) {
        Vehicle saved = vehicles.findById(target.getId()).orElseThrow();
        saved.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        vehicles.save(saved);
    }

    private Driver driver(String firstName, String lastName, String licenceNumber) {
        Driver created = TestData.driver(companyA);
        created.setFname(firstName);
        created.setLname(lastName);
        created.setLicenceNumber(licenceNumber);
        return drivers.save(created);
    }

    private Tourist tourist() {
        User user = users.save(TestData.user());
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        return tourists.save(tourist);
    }

    /** A booking made 10 minutes ago: an unpaid one still holds its seats. */
    private Booking booking(Trip target, Tourist tourist, BookingState state) {
        Booking booking = new Booking();
        booking.setTrip(target);
        booking.setTourist(tourist);
        booking.setSeats(2);
        booking.setPrice(new BigDecimal("30.00"));
        booking.setStatus(bookingStatuses.findByStatus(state).orElseThrow());
        booking.setCreatedAt(NOW.minusSeconds(600));
        return bookings.save(booking);
    }

    // ----- Checks -----

    private Trip reload(Trip target) {
        return trips.findById(target.getId()).orElseThrow();
    }

    private TripState stateOf(Trip target) {
        return tripStatuses.findById(target.getStatus().getId()).orElseThrow().getStatus();
    }

    private VehicleState stateOf(Vehicle target) {
        Vehicle saved = vehicles.findById(target.getId()).orElseThrow();
        return vehicleStatuses.findById(saved.getStatus().getId()).orElseThrow().getStatus();
    }

    private BookingState stateOf(Booking target) {
        Booking saved = bookings.findById(target.getId()).orElseThrow();
        return bookingStatuses.findById(saved.getStatus().getId()).orElseThrow().getStatus();
    }

    private void assertStillScheduled(Trip target) {
        Trip saved = reload(target);
        assertThat(stateOf(saved)).isEqualTo(TripState.SCHEDULED);
        assertThat(saved.getActualStart()).isNull();
    }

    private void assertTimes(Trip target, Instant actualStart, Instant actualEnd) {
        Trip saved = reload(target);
        assertThat(saved.getActualStart()).isEqualTo(actualStart);
        assertThat(saved.getActualEnd()).isEqualTo(actualEnd);
    }
}
