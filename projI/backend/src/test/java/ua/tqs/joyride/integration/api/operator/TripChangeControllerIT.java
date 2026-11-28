package ua.tqs.joyride.integration.api.operator;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.Notification;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentAlloc;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.tourist.ItineraryRepository;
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
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.repository.payment.PaymentMethodRepository;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.support.RecordingPaymentGateway;
import ua.tqs.joyride.support.RecordingPaymentGatewayConfiguration;
import ua.tqs.joyride.support.TestCurrentUserConfiguration;
import ua.tqs.joyride.support.TestCurrentUserProvider;

/**
 * REST API of changing and cancelling trips (SCRUM-55): {@code PUT /api/v1/company/trips/{id}} and
 * {@code PUT /api/v1/company/trips/{id}/state}, with real bookings, payments and itineraries in PostgreSQL, and a
 * recording payment gateway in place of Stripe. "Now" is 2026-12-01 09:00 UTC; the trip runs on 2026-12-02 from 16:00
 * to 17:30 UTC.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class,
    RecordingPaymentGatewayConfiguration.class, TripChangeControllerIT.FixedClock.class})
@SuppressWarnings("java:S1192") // the same instants and texts in several requests read better inline
class TripChangeControllerIT {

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
    private RecordingPaymentGateway gateway;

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
    private PaymentRepository payments;

    @Autowired
    private PaymentAllocRepository paymentAllocs;

    @Autowired
    private PaymentMethodRepository paymentMethods;

    @Autowired
    private ItineraryRepository itineraries;

    @Autowired
    private NotificationRepository notifications;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    private Company companyA;
    private Company companyB;
    private Hub hubA;
    private Trip trip;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.requestSpecification = new RequestSpecBuilder()
            .addHeader("Authorization", "Bearer " + TestCurrentUserProvider.BEARER_TOKEN).build();
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        hubA = hubs.save(TestData.hub(companyA, null));
        // Open until 02:00 (after midnight, BR31), so every trip of these tests fits its opening hours (SCRUM-70 AC9)
        hubA.setOpeningHours(LocalTime.of(8, 0));
        hubA.setClosingHours(LocalTime.of(2, 0));
        hubA = hubs.save(hubA);
        trip = trip(companyA, hubA, "Ria at sunset", START, END);
        currentUser.logInAsOperatorOf(companyA.getId());
        gateway.clear();
    }

    @AfterEach
    void tearDown() {
        RestAssured.reset();
        currentUser.logOut();
        gateway.clear();
        // Children before parents, for the foreign keys
        for (String table : List.of("notification", "refund", "payment_alloc", "payment", "booking", "itinerary_trip",
                "itinerary", "trip", "maintenance_ticket", "vehicle", "driver", "hub", "tourist", "users",
                "company")) {
            jdbc.update("delete from " + table);
        }
    }

    // ----- AC1: change the details -----

    @Test
    void changesTheDetailsAndTheTripStaysScheduled() { // AC1
        Map<String, Object> body = changes("2026-12-02T18:00:00Z", "2026-12-02T20:30:00Z", 25, "18.50");
        body.put("title", "Ria at night");

        change(body).then().statusCode(200)
            .body("id", equalTo(trip.getId().toString()))
            .body("title", equalTo("Ria at night"))
            .body("scheduledStart", equalTo("2026-12-02T18:00:00Z"))
            .body("scheduledEnd", equalTo("2026-12-02T20:30:00Z"))
            .body("durationMinutes", equalTo(150))
            .body("capacity", equalTo(25))
            .body("pricePerSeat", equalTo(18.5f))
            .body("state", equalTo("SCHEDULED"));

        Trip saved = trips.findById(trip.getId()).orElseThrow();
        assertThat(saved.getCapacity()).isEqualTo(25);
        assertThat(saved.getPrice()).isEqualByComparingTo("18.50");
    }

    @Test
    void refusesAnInvalidChangeAndNamesTheField() { // AC1, as when creating a trip
        Map<String, Object> body = changes("2026-12-02T16:00:00Z", "2026-12-02T17:30:00Z", 0, "15.00");

        change(body).then().statusCode(400).contentType(PROBLEM_JSON).body("errors", hasKey("capacity"));
        assertThat(trips.findById(trip.getId()).orElseThrow().getCapacity()).isEqualTo(20);
    }

    // ----- AC2: capacity -----

    @Test
    void refusesACapacityBelowTheSeatsBooked() { // AC2
        booking(trip, tourist(), 6, BookingState.CONFIRMED);
        booking(trip, tourist(), 4, BookingState.CONFIRMED);

        change(changes("2026-12-02T16:00:00Z", "2026-12-02T17:30:00Z", 8, "15.00"))
            .then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", equalTo("The capacity cannot be lower than the 10 seats already booked."));
        assertThat(trips.findById(trip.getId()).orElseThrow().getCapacity()).isEqualTo(20);
    }

    // ----- AC3: price -----

    @Test
    void aPriceChangeLeavesTheBookingsPricesAlone() { // AC3
        Booking booked = booking(trip, tourist(), 2, BookingState.CONFIRMED);

        change(changes("2026-12-02T16:00:00Z", "2026-12-02T17:30:00Z", 20, "25.00"))
            .then().statusCode(200).body("pricePerSeat", equalTo(25.0f));

        assertThat(bookings.findById(booked.getId()).orElseThrow().getPrice()).isEqualByComparingTo("30.00");
    }

    // ----- AC4: reschedule -----

    @Test
    void aRescheduleKeepsTheBookingsNotifiesTheTouristsAndAllowsAFullRefund() { // AC4
        Tourist tourist = tourist();
        Booking booked = booking(trip, tourist, 2, BookingState.CONFIRMED);

        change(changes("2026-12-02T18:00:00Z", "2026-12-02T19:30:00Z", 20, "15.00")).then().statusCode(200);

        Booking after = bookings.findById(booked.getId()).orElseThrow();
        assertThat(stateOf(after)).isEqualTo(BookingState.CONFIRMED);
        assertThat(after.getRescheduledAt()).isEqualTo(Instant.parse("2026-12-01T09:00:00Z"));
        List<Notification> received = notifications.findByUserIdOrderByCreatedAtDesc(tourist.getUserId());
        assertThat(received).singleElement().satisfies(notification -> {
            assertThat(notification.getType()).isEqualTo(NotificationType.TRIP_RESCHEDULED);
            assertThat(notification.getMessage()).contains("Ria at sunset", "rescheduled", "full refund");
        });
    }

    // ----- AC5: the assigned vehicle and driver must be free -----

    @Test
    void refusesARescheduleThatClashesWithAnotherTripOfTheVehicle() { // AC5
        Vehicle vehicle = vehicle(companyA, "BUS-01");
        assign(trip, vehicle, driver(companyA, "Ana", "Sample", "AV-000001"));
        Trip other = trip(companyA, hubA, "Evening canal", Instant.parse("2026-12-02T18:00:00Z"),
                Instant.parse("2026-12-02T19:00:00Z"));
        assign(other, vehicle, driver(companyA, "Rui", "Sample", "AV-000002"));

        change(changes("2026-12-02T17:30:00Z", "2026-12-02T18:30:00Z", 20, "15.00"))
            .then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("BUS-01"))
            .body("detail", containsString("not available"));
        assertThat(trips.findById(trip.getId()).orElseThrow().getScheduledStart()).isEqualTo(START);
    }

    @Test
    void refusesARescheduleThatClashesWithAnotherTripOfTheDriver() { // AC5
        Driver driver = driver(companyA, "Ana", "Sample", "AV-000001");
        assign(trip, vehicle(companyA, "BUS-01"), driver);
        Trip other = trip(companyA, hubA, "Evening canal", Instant.parse("2026-12-02T18:00:00Z"),
                Instant.parse("2026-12-02T19:00:00Z"));
        assign(other, vehicle(companyA, "BUS-02"), driver);

        change(changes("2026-12-02T17:30:00Z", "2026-12-02T18:30:00Z", 20, "15.00"))
            .then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("Ana Sample"))
            .body("detail", containsString("not available"));
    }

    @Test
    void acceptsARescheduleRightAfterAnotherTripOfTheVehicle() { // AC5, with the 15-min turnaround gap (SCRUM-70, BR8)
        Vehicle vehicle = vehicle(companyA, "BUS-01");
        assign(trip, vehicle, driver(companyA, "Ana", "Sample", "AV-000001"));
        Trip other = trip(companyA, hubA, "Evening canal", Instant.parse("2026-12-02T18:00:00Z"),
                Instant.parse("2026-12-02T19:00:00Z"));
        assign(other, vehicle, driver(companyA, "Rui", "Sample", "AV-000002"));

        change(changes("2026-12-02T19:15:00Z", "2026-12-02T20:15:00Z", 20, "15.00")).then().statusCode(200);
    }

    // ----- SCRUM-56 AC4, AC5, AC7: the assigned vehicle and driver must still fit (agreed with the PO) -----

    @Test
    void refusesAChangeTheAssignedVehicleOrDriverNoLongerFits() {
        Driver driver = driver(companyA, "Ana", "Sample", "AV-000001");
        driver.setLicenceExpiry(LocalDate.of(2026, 12, 2));
        drivers.save(driver);
        assign(trip, vehicle(companyA, "BUS-01"), driver);
        Map<String, Object> otherHub = changes(START.toString(), END.toString(), 20, "15.00");
        Hub ilhavo = TestData.hub(companyA, null);
        ilhavo.setName("Ilhavo Hub");
        otherHub.put("hubId", hubs.save(ilhavo).getId().toString());

        change(changes(START.toString(), END.toString(), 21, "15.00"))
            .then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", equalTo("The vehicle does not have enough seats: BUS-01 has 20, and the trip takes 21."));
        change(otherHub)
            .then().statusCode(422)
            .body("detail", equalTo(
                    "The vehicle is not at the trip's departure hub: BUS-01 is not kept at Ilhavo Hub."));
        change(changes(START.toString(), "2026-12-03T10:00:00Z", 20, "15.00"))
            .then().statusCode(422).body("detail", containsString("expires on 2026-12-02"));

        Trip saved = trips.findById(trip.getId()).orElseThrow();
        assertThat(saved.getCapacity()).isEqualTo(20);
        assertThat(saved.getHub().getId()).isEqualTo(hubA.getId());
        assertThat(saved.getScheduledEnd()).isEqualTo(END);
    }

    // ----- SCRUM-56, agreed with the PO: a vehicle out of service leaves its trips and their tourists are told -----

    @Test
    void aVehicleSentToMaintenanceKeepsTheBookingsAndTellsTheirTourists() {
        Vehicle vehicle = vehicle(companyA, "BUS-01");
        vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.RESERVED).orElseThrow());
        vehicles.save(vehicle);
        assign(trip, vehicle, driver(companyA, "Ana", "Sample", "AV-000001"));
        Tourist tourist = tourist();
        Booking booked = booking(trip, tourist, 2, BookingState.CONFIRMED);
        Tourist cancelledTourist = tourist();
        booking(trip, cancelledTourist, 1, BookingState.CANCELLED);

        // SCRUM-66: only a maintenance ticket puts a vehicle into maintenance
        given().contentType(ContentType.JSON)
            .body(Map.of("vehicleId", vehicle.getId().toString(), "title", "Broken engine", "priority", "HIGH"))
            .when().post("/api/v1/maintenance-tickets")
            .then().statusCode(201);

        assertThat(trips.findById(trip.getId()).orElseThrow().getVehicle()).isNull();
        assertThat(stateOf(bookings.findById(booked.getId()).orElseThrow())).isEqualTo(BookingState.CONFIRMED);
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(tourist.getUserId())).singleElement()
            .satisfies(notification -> {
                assertThat(notification.getType()).isEqualTo(NotificationType.TRIP_VEHICLE_WITHDRAWN);
                assertThat(notification.getTrip().getId()).isEqualTo(trip.getId());
                assertThat(notification.getMessage()).contains("Ria at sunset", "taken out of service");
            });
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(cancelledTourist.getUserId())).isEmpty();
    }

    // ----- AC6: cancel -----

    @Test
    void cancelsTheTripAndFreesItsVehicleAndDriver() { // AC6
        assign(trip, vehicle(companyA, "BUS-01"), driver(companyA, "Ana", "Sample", "AV-000001"));

        cancel(trip).then().statusCode(200)
            .body("state", equalTo("CANCELLED"))
            .body("vehicleId", nullValue())
            .body("driverId", nullValue())
            .body("visibleToTourists", equalTo(false));

        Trip saved = trips.findById(trip.getId()).orElseThrow();
        assertThat(tripStatuses.findById(saved.getStatus().getId()).orElseThrow().getStatus())
                .isEqualTo(TripState.CANCELLED);
        assertThat(saved.getVehicle()).isNull();
        assertThat(saved.getDriver()).isNull();
    }

    @Test
    void onlyCancellingIsAllowedThroughTheState() {
        given().contentType(ContentType.JSON).body(Map.of("state", "COMPLETED"))
            .when().put(TRIPS + "/" + trip.getId() + "/state")
            .then().statusCode(422).contentType(PROBLEM_JSON);
        given().contentType(ContentType.JSON).body(Map.of())
            .when().put(TRIPS + "/" + trip.getId() + "/state")
            .then().statusCode(400).body("errors", hasKey("state"));
    }

    // ----- AC7, AC8: bookings -----

    @Test
    void refundsAndNotifiesTheBookingsPaidOnline() { // AC7
        Tourist tourist = tourist();
        Booking paidOnline = booking(trip, tourist, 3, BookingState.CONFIRMED);
        payment(paidOnline, PaymentMethodType.CARD);

        cancel(trip).then().statusCode(200);

        assertThat(stateOf(bookings.findById(paidOnline.getId()).orElseThrow())).isEqualTo(BookingState.CANCELLED);
        assertThat(gateway.refunds()).containsExactly(
                new RecordingPaymentGateway.Refund(paidOnline.getId(), new BigDecimal("45.00")));
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(tourist.getUserId())).singleElement()
                .satisfies(notification -> {
                    assertThat(notification.getType()).isEqualTo(NotificationType.TRIP_CANCELLED);
                    assertThat(notification.getMessage()).contains("Ria at sunset", "cancelled", "refund");
                });
    }

    @Test
    void cancelsTheUnpaidAndPayInPersonBookingsWithoutARefund() { // AC8
        Tourist unpaidTourist = tourist();
        Booking unpaid = booking(trip, unpaidTourist, 1, BookingState.PENDING_PAYMENT);
        Tourist cashTourist = tourist();
        Booking cash = booking(trip, cashTourist, 2, BookingState.CONFIRMED);
        payment(cash, PaymentMethodType.CASH);

        cancel(trip).then().statusCode(200);

        assertThat(stateOf(bookings.findById(unpaid.getId()).orElseThrow())).isEqualTo(BookingState.CANCELLED);
        assertThat(stateOf(bookings.findById(cash.getId()).orElseThrow())).isEqualTo(BookingState.CANCELLED);
        assertThat(gateway.refunds()).isEmpty();
        for (Tourist tourist : List.of(unpaidTourist, cashTourist)) {
            assertThat(notifications.findByUserIdOrderByCreatedAtDesc(tourist.getUserId())).singleElement()
                    .satisfies(notification -> assertThat(notification.getMessage())
                            .contains("cancelled").doesNotContain("refund"));
        }
    }

    @Test
    void leavesExpiredAndCancelledBookingsAlone() { // AC7, AC8: only the bookings still active
        Tourist tourist = tourist();
        Booking expired = booking(trip, tourist, 1, BookingState.EXPIRED);

        cancel(trip).then().statusCode(200);

        assertThat(stateOf(bookings.findById(expired.getId()).orElseThrow())).isEqualTo(BookingState.EXPIRED);
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(tourist.getUserId())).isEmpty();
    }

    // ----- AC9: itineraries -----

    @Test
    void cancelsOnlyTheItinerarysBookingOfThisTrip() { // AC9
        Tourist tourist = tourist();
        Trip otherCompanysTrip = trip(companyB, hubs.save(TestData.hub(companyB, null)), "Costa Nova by tuk-tuk",
                Instant.parse("2026-12-02T19:00:00Z"), Instant.parse("2026-12-02T20:00:00Z"));
        Itinerary itinerary = itineraries.save(TestData.itinerary(users.findById(tourist.getUserId()).orElseThrow(),
                companyA));
        Booking ours = booking(trip, tourist, 2, BookingState.CONFIRMED);
        Booking theirs = booking(otherCompanysTrip, tourist, 2, BookingState.CONFIRMED);
        ours.setItinerary(itinerary);
        theirs.setItinerary(itinerary);
        bookings.saveAll(List.of(ours, theirs));
        payment(ours, PaymentMethodType.MB_WAY);
        payment(theirs, PaymentMethodType.MB_WAY);

        cancel(trip).then().statusCode(200);

        assertThat(stateOf(bookings.findById(ours.getId()).orElseThrow())).isEqualTo(BookingState.CANCELLED);
        assertThat(stateOf(bookings.findById(theirs.getId()).orElseThrow())).isEqualTo(BookingState.CONFIRMED);
        assertThat(gateway.refunds()).extracting(RecordingPaymentGateway.Refund::bookingId)
                .containsExactly(ours.getId());
    }

    // ----- AC10, AC11: only the company's scheduled trips -----

    @ParameterizedTest
    @EnumSource(value = TripState.class, names = {"IN_PROGRESS", "COMPLETED", "CANCELLED"})
    void refusesToChangeOrCancelATripThatIsNotScheduled(TripState state) { // AC10
        trip.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        trips.save(trip);

        change(changes("2026-12-02T18:00:00Z", "2026-12-02T19:30:00Z", 30, "15.00"))
            .then().statusCode(422).contentType(PROBLEM_JSON);
        cancel(trip).then().statusCode(422).contentType(PROBLEM_JSON);

        Trip unchanged = trips.findById(trip.getId()).orElseThrow();
        assertThat(unchanged.getCapacity()).isEqualTo(20);
        assertThat(unchanged.getScheduledStart()).isEqualTo(START);
        assertThat(tripStatuses.findById(unchanged.getStatus().getId()).orElseThrow().getStatus()).isEqualTo(state);
    }

    @Test
    void refusesToChangeOrCancelATripOfAnotherCompany() { // AC11
        currentUser.logInAsOperatorOf(companyB.getId());

        change(changes("2026-12-02T18:00:00Z", "2026-12-02T19:30:00Z", 30, "15.00"))
            .then().statusCode(403).contentType(PROBLEM_JSON);
        cancel(trip).then().statusCode(403).contentType(PROBLEM_JSON);

        Trip unchanged = trips.findById(trip.getId()).orElseThrow();
        assertThat(unchanged.getCapacity()).isEqualTo(20);
        assertThat(tripStatuses.findById(unchanged.getStatus().getId()).orElseThrow().getStatus())
                .isEqualTo(TripState.SCHEDULED);
    }

    @Test
    void aTripThatDoesNotExistIsNotFound() {
        given().contentType(ContentType.JSON).body(changes("2026-12-02T18:00:00Z", "2026-12-02T19:30:00Z", 30, "15.00"))
            .when().put(TRIPS + "/" + UUID.randomUUID())
            .then().statusCode(404);
        given().contentType(ContentType.JSON).body(Map.of("state", "CANCELLED"))
            .when().put(TRIPS + "/" + UUID.randomUUID() + "/state")
            .then().statusCode(404);
    }

    // ----- Requests -----

    private Response change(Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().put(TRIPS + "/" + trip.getId());
    }

    private static Response cancel(Trip trip) {
        return given().contentType(ContentType.JSON).body(Map.of("state", "CANCELLED"))
            .when().put(TRIPS + "/" + trip.getId() + "/state");
    }

    private Map<String, Object> changes(String start, String end, int capacity, String price) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "Ria at sunset");
        body.put("hubId", hubA.getId().toString());
        body.put("route", List.of(stop("Canal Central", 40.6411, -8.6536), stop("Costa Nova", 40.6119, -8.7517)));
        body.put("scheduledStart", start);
        body.put("scheduledEnd", end);
        body.put("capacity", capacity);
        body.put("pricePerSeat", new BigDecimal(price));
        return body;
    }

    private static Map<String, Object> stop(String name, double latitude, double longitude) {
        Map<String, Object> stop = new LinkedHashMap<>();
        stop.put("name", name);
        stop.put("latitude", latitude);
        stop.put("longitude", longitude);
        return stop;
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

    private Vehicle vehicle(Company company, String code) {
        Vehicle vehicle = TestData.vehicle(company, hubA);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        return vehicles.save(vehicle);
    }

    private Driver driver(Company company, String firstName, String lastName, String licenceNumber) {
        Driver driver = TestData.driver(company);
        driver.setFname(firstName);
        driver.setLname(lastName);
        driver.setLicenceNumber(licenceNumber);
        return drivers.save(driver);
    }

    private void assign(Trip target, Vehicle vehicle, Driver driver) {
        target.setVehicle(vehicle);
        target.setDriver(driver);
        trips.save(target);
    }

    private Tourist tourist() {
        User user = users.save(TestData.user());
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        return tourists.save(tourist);
    }

    private Booking booking(Trip target, Tourist tourist, int seats, BookingState state) {
        Booking booking = new Booking();
        booking.setTrip(target);
        booking.setTourist(tourist);
        booking.setSeats(seats);
        booking.setPrice(target.getPrice().multiply(BigDecimal.valueOf(seats)));
        booking.setStatus(bookingStatuses.findByStatus(state).orElseThrow());
        booking.setCreatedAt(Instant.parse("2026-12-01T08:55:00Z"));
        return bookings.save(booking);
    }

    private void payment(Booking booking, PaymentMethodType method) {
        Payment payment = new Payment();
        payment.setMethod(paymentMethods.findByMethod(method).orElseThrow());
        payment.setAmount(booking.getPrice());
        payment.setTourist(booking.getTourist());
        payments.save(payment);
        PaymentAlloc allocation = new PaymentAlloc();
        allocation.setPayment(payment);
        allocation.setBooking(booking);
        allocation.setAmount(booking.getPrice());
        allocation.setCompany(booking.getTrip().getCompany());
        paymentAllocs.save(allocation);
    }

    private BookingState stateOf(Booking booking) {
        return bookingStatuses.findById(booking.getStatus().getId()).orElseThrow().getStatus();
    }
}
