package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.config.HeaderConfig;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ua.tqs.joyride.entity.Itinerary;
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
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentAlloc;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.ItineraryRepository;
import ua.tqs.joyride.repository.NotificationRepository;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.repository.payment.PaymentMethodRepository;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.support.MutableClock;
import ua.tqs.joyride.support.RecordingPaymentGateway;

/**
 * Steps of trip_change_cancel.feature (SCRUM-55). The operator changes and cancels trips through the API
 * ({@code PUT /api/v1/company/trips/{id}} and {@code /state}); the bookings, payments and assignments the scenarios
 * start from are saved directly, as their own stories own them. Refunds go to {@link RecordingPaymentGateway}, in
 * place of Stripe; notifications are read from the database.
 */
public class TripChangeSteps {

    private static final String COMPANY_TRIPS = "/api/v1/company/trips";

    private final CommonSteps common;
    private final HubSteps hubSteps;
    private final Repositories repositories;
    private final RecordingPaymentGateway gateway;
    private final MutableClock clock;
    private final JdbcTemplate jdbc;

    private final Map<String, UUID> tripIdsByTitle = new HashMap<>();
    private final Map<String, Booking> bookingsByTrip = new HashMap<>();
    private final List<UUID> touristUserIds = new ArrayList<>();
    private Trip snapshot;
    private Booking lastBooking;
    private Tourist lastTourist;

    /** The repositories the scenarios fill, in one place. */
    @SuppressWarnings("java:S107") // one repository per table the scenarios fill
    public record Repositories(TripRepository trips, TripStatusRepository tripStatuses, HubRepository hubs,
            VehicleRepository vehicles, VehicleTypeRepository vehicleTypes, DriverRepository drivers,
            UserRepository users, TouristRepository tourists, BookingRepository bookings,
            BookingStatusRepository bookingStatuses, PaymentRepository payments, PaymentAllocRepository paymentAllocs,
            PaymentMethodRepository paymentMethods, ItineraryRepository itineraries,
            NotificationRepository notifications) {
    }

    @SuppressWarnings("java:S107") // one repository per table the scenarios fill
    public TripChangeSteps(CommonSteps common, HubSteps hubSteps, TripRepository trips,
            TripStatusRepository tripStatuses, HubRepository hubs, VehicleRepository vehicles,
            VehicleTypeRepository vehicleTypes, DriverRepository drivers, UserRepository users,
            TouristRepository tourists, BookingRepository bookings, BookingStatusRepository bookingStatuses,
            PaymentRepository payments, PaymentAllocRepository paymentAllocs, PaymentMethodRepository paymentMethods,
            ItineraryRepository itineraries, NotificationRepository notifications, RecordingPaymentGateway gateway,
            MutableClock clock, JdbcTemplate jdbc) {
        this.common = common;
        this.hubSteps = hubSteps;
        this.repositories = new Repositories(trips, tripStatuses, hubs, vehicles, vehicleTypes, drivers, users,
                tourists, bookings, bookingStatuses, payments, paymentAllocs, paymentMethods, itineraries,
                notifications);
        this.gateway = gateway;
        this.clock = clock;
        this.jdbc = jdbc;
    }

    @ParameterType("paid online|paid in person|unpaid")
    public PaymentMethodType paymentKind(String text) {
        return switch (text) {
            case "paid online" -> PaymentMethodType.CARD;
            case "paid in person" -> PaymentMethodType.CASH;
            default -> null;
        };
    }

    /** Before {@link CommonSteps} deletes bookings, trips and companies: what only these scenarios create. */
    @After(order = 20000)
    public void deleteWhatReferencesBookingsAndTrips() {
        gateway.clear();
        jdbc.update("delete from notification");
        jdbc.update("delete from refund");
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
        jdbc.update("delete from booking where itinerary_id is not null");
        jdbc.update("delete from itinerary_trip");
        jdbc.update("delete from itinerary");
    }

    /** After {@link CommonSteps} deleted the bookings: the tourists these scenarios created. */
    @After(order = 5000)
    public void deleteTheTourists() {
        repositories.tourists().deleteAllById(touristUserIds);
        repositories.users().deleteAllById(touristUserIds);
        touristUserIds.clear();
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Given
    // ---------------------------------------------------------------------------------------------------------------

    @Given("{string} has a SCHEDULED trip {string} from the hub {string}, from {string} to {string}, "
            + "with {int} seats at {bigdecimal} per seat")
    public void companyHasAScheduledTrip(String companyName, String title, String hubName, String start, String end,
            int capacity, BigDecimal price) {
        Hub hub = repositories.hubs().findById(hubSteps.hubId(hubName)).orElseThrow();
        Trip trip = TestData.trip(common.company(companyName), hub, null);
        trip.setTitle(title);
        trip.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
                + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        trip.setScheduledStart(Instant.parse(start));
        trip.setScheduledEnd(Instant.parse(end));
        trip.setCapacity(capacity);
        trip.setPrice(price);
        trip.setStatus(repositories.tripStatuses().findByStatus(TripState.SCHEDULED).orElseThrow());
        tripIdsByTitle.put(title, repositories.trips().save(trip).getId());
    }

    /** Assigning a vehicle and a driver is another story: saved directly. */
    @Given("the trip {string} has the vehicle {string} and the driver {string}")
    public void theTripHasTheVehicleAndTheDriver(String title, String code, String driverName) {
        Trip trip = trip(title);
        trip.setVehicle(vehicle(trip, code));
        trip.setDriver(driver(trip, driverName));
        repositories.trips().save(trip);
    }

    @Given("the {word} {string} also has the trip {string} from {string} to {string}")
    public void alsoHasTheTrip(String resource, String name, String title, String start, String end) {
        Trip assigned = trip("Ria at sunset");
        companyHasAScheduledTrip(common.loggedInCompany().getName(), title, "Aveiro Hub", start, end, 20,
                new BigDecimal("15.00"));
        Trip other = trip(title);
        if ("vehicle".equals(resource)) {
            other.setVehicle(assigned.getVehicle());
            other.setDriver(driver(other, "Rui Other"));
        } else {
            other.setVehicle(vehicle(other, "BUS-99"));
            other.setDriver(assigned.getDriver());
        }
        repositories.trips().save(other);
    }

    @Given("a tourist has a {word} booking of {int} seats on the trip {string}, {paymentKind}")
    public void aTouristHasABooking(String state, int seats, String title, PaymentMethodType payment) {
        lastTourist = tourist();
        lastBooking = booking(trip(title), lastTourist, seats, BookingState.valueOf(state), payment, null);
    }

    @Given("a tourist has an itinerary with CONFIRMED bookings, paid online, on the trips {string} and {string}")
    public void aTouristHasAnItinerary(String first, String second) {
        lastTourist = tourist();
        User user = repositories.users().findById(lastTourist.getUserId()).orElseThrow();
        Itinerary itinerary = repositories.itineraries().save(TestData.itinerary(user, trip(first).getCompany()));
        for (String title : List.of(first, second)) {
            bookingsByTrip.put(title, booking(trip(title), lastTourist, 2, BookingState.CONFIRMED,
                    PaymentMethodType.MB_WAY, itinerary));
        }
    }

    @Given("the trip {string} has the state {word}")
    public void theTripHasTheState(String title, String state) {
        Trip trip = trip(title);
        trip.setStatus(repositories.tripStatuses().findByStatus(TripState.valueOf(state)).orElseThrow());
        repositories.trips().save(trip);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // When
    // ---------------------------------------------------------------------------------------------------------------

    @When("I change the trip {string} to run from {string} to {string} with {int} seats at {bigdecimal} per seat")
    public void iChangeTheTrip(String title, String start, String end, int capacity, BigDecimal price) {
        snapshot = trip(title);
        common.setResponse(given().contentType(ContentType.JSON)
                .body(changes(snapshot, start, end, capacity, price))
                .when().put(COMPANY_TRIPS + "/" + snapshot.getId()));
    }

    @When("I cancel the trip {string}")
    public void iCancelTheTrip(String title) {
        snapshot = trip(title);
        common.setResponse(given().contentType(ContentType.JSON).body(Map.of("state", "CANCELLED"))
                .when().put(COMPANY_TRIPS + "/" + snapshot.getId() + "/state"));
    }

    @When("the operator of {string} cancels the trip {string}")
    public void theOperatorCancelsTheTrip(String companyName, String title) {
        common.iAmLoggedInAsAnOperatorOf(companyName);
        iCancelTheTrip(title);
    }

    /** Change: one more seat, the same schedule and price; cancel: the state CANCELLED. */
    @When("I try to {word} the trip {string}")
    public void iTryTo(String action, String title) {
        Trip trip = trip(title);
        if ("cancel".equals(action)) {
            iCancelTheTrip(title);
        } else {
            iChangeTheTrip(title, trip.getScheduledStart().toString(), trip.getScheduledEnd().toString(),
                    trip.getCapacity() + 1, trip.getPrice());
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Then
    // ---------------------------------------------------------------------------------------------------------------

    @Then("the trip {string} runs from {string} to {string} with {int} seats at {bigdecimal} per seat")
    public void theTripRuns(String title, String start, String end, int capacity, BigDecimal price) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
        Trip trip = trip(title);
        assertThat(trip.getScheduledStart()).isEqualTo(Instant.parse(start));
        assertThat(trip.getScheduledEnd()).isEqualTo(Instant.parse(end));
        assertThat(trip.getCapacity()).isEqualTo(capacity);
        assertThat(trip.getPrice()).isEqualByComparingTo(price);
    }

    @Then("the trip {string} stays in the state {word}")
    public void theTripStaysInTheState(String title, String state) {
        assertThat(stateOf(trip(title))).isEqualTo(TripState.valueOf(state));
    }

    @Then("the trip {string} is in the state {word}")
    public void theTripIsInTheState(String title, String state) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
        assertThat(stateOf(trip(title))).isEqualTo(TripState.valueOf(state));
    }

    @Then("the change is rejected")
    public void theChangeIsRejected() {
        assertThat(common.response().statusCode()).isEqualTo(422);
        assertThat(trip(snapshot.getTitle()).getScheduledStart()).isEqualTo(snapshot.getScheduledStart());
        assertThat(trip(snapshot.getTitle()).getCapacity()).isEqualTo(snapshot.getCapacity());
    }

    @Then("I am told the capacity cannot be lower than the {int} seats already booked")
    public void iAmToldTheCapacityCannotBeLower(int seats) {
        assertThat(common.response().<String>path("detail"))
                .isEqualTo("The capacity cannot be lower than the " + seats + " seats already booked.");
    }

    @Then("I am told that {string} is not available at that time")
    public void iAmToldThatIsNotAvailable(String name) {
        assertThat(common.response().<String>path("detail")).contains(name, "not available");
    }

    @Then("the existing booking keeps the price of {bigdecimal} it was made at")
    public void theExistingBookingKeepsItsPrice(BigDecimal price) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
        assertThat(repositories.bookings().findById(lastBooking.getId()).orElseThrow().getPrice())
                .isEqualByComparingTo(price);
    }

    @Then("a new booking of {int} seats on the trip {string} costs {bigdecimal}")
    public void aNewBookingCosts(int seats, String title, BigDecimal price) {
        Response booked = asAnotherTourist()
                .contentType(ContentType.JSON)
                .body(Map.of("tripId", trip(title).getId().toString(), "seats", seats))
                .when().post("/api/v1/bookings");
        assertThat(booked.statusCode()).as(booked.asString()).isEqualTo(201);
        assertThat(new BigDecimal(booked.<Object>path("price").toString())).isEqualByComparingTo(price);
    }

    @Then("the booking remains {word}")
    public void theBookingRemains(String state) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
        assertThat(bookingStateOf(lastBooking)).isEqualTo(BookingState.valueOf(state));
    }

    @Then("the tourist is notified of the new schedule")
    public void theTouristIsNotifiedOfTheNewSchedule() {
        assertThat(notificationsOf(lastTourist)).singleElement().satisfies(notification -> {
            assertThat(notification.getType()).isEqualTo(NotificationType.TRIP_RESCHEDULED);
            assertThat(notification.getMessage()).contains("rescheduled");
        });
    }

    /**
     * The tourist cancels it (SCRUM-61) an hour before the new start, when BR16 alone would give nothing back: as
     * the trip was rescheduled, all of it is refunded, through Stripe.
     */
    @Then("the tourist can cancel that booking with a full refund, whatever the usual cancellation rules")
    public void theTouristCanCancelWithAFullRefund() {
        Booking booking = repositories.bookings().findById(lastBooking.getId()).orElseThrow();
        assertThat(booking.getRescheduledAt()).isNotNull();
        Trip rescheduled = repositories.trips().findById(booking.getTrip().getId()).orElseThrow();
        clock.setInstant(rescheduled.getScheduledStart().minus(Duration.ofHours(1)));
        User tourist = repositories.users().findById(lastTourist.getUserId()).orElseThrow();

        Response cancelled = given()
                .config(RestAssured.config().headerConfig(
                        HeaderConfig.headerConfig().overwriteHeadersWithName(HttpHeaders.AUTHORIZATION)))
                .header(HttpHeaders.AUTHORIZATION, common.authorizationOf(tourist, "TOURIST"))
                .when().post("/api/v1/bookings/" + booking.getId() + "/cancellation");

        assertThat(cancelled.statusCode()).as(cancelled.asString()).isEqualTo(200);
        assertThat(cancelled.<Integer>path("bookings[0].refundPercent")).isEqualTo(100);
        assertThat(gateway.refunds()).containsExactly(
                new RecordingPaymentGateway.Refund(booking.getId(), booking.getPrice()));
    }

    @Then("the trip {string} no longer appears in tourists' trip search")
    public void theTripNoLongerAppearsInTheSearch(String title) {
        Response found = asAnotherTourist().when().get("/api/v1/trips");
        assertThat(found.statusCode()).isEqualTo(200);
        assertThat(found.jsonPath().<String>getList("title")).doesNotContain(title);
    }

    @Then("the vehicle and driver of the trip {string} are no longer assigned for that time slot")
    public void theVehicleAndDriverAreNoLongerAssigned(String title) {
        Trip trip = trip(title);
        assertThat(trip.getVehicle()).isNull();
        assertThat(trip.getDriver()).isNull();
    }

    @Then("the booking changes to the state {word}")
    public void theBookingChangesToTheState(String state) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
        assertThat(bookingStateOf(lastBooking)).isEqualTo(BookingState.valueOf(state));
    }

    @Then("the tourist gets a full refund of {bigdecimal} through Stripe")
    public void theTouristGetsAFullRefund(BigDecimal amount) {
        assertThat(gateway.refunds()).singleElement().satisfies(refund -> {
            assertThat(refund.bookingId()).isEqualTo(lastBooking.getId());
            assertThat(refund.amount()).isEqualByComparingTo(amount);
        });
    }

    @Then("the tourist is notified of the cancellation and the refund")
    public void theTouristIsNotifiedOfTheCancellationAndTheRefund() {
        assertThat(notificationsOf(lastTourist)).singleElement().satisfies(notification -> {
            assertThat(notification.getType()).isEqualTo(NotificationType.TRIP_CANCELLED);
            assertThat(notification.getMessage()).contains("cancelled", "refund");
        });
    }

    @Then("no refund is issued")
    public void noRefundIsIssued() {
        assertThat(gateway.refunds()).isEmpty();
    }

    @Then("the tourist is notified of the cancellation")
    public void theTouristIsNotifiedOfTheCancellation() {
        assertThat(notificationsOf(lastTourist)).singleElement().satisfies(notification -> {
            assertThat(notification.getType()).isEqualTo(NotificationType.TRIP_CANCELLED);
            assertThat(notification.getMessage()).contains("cancelled").doesNotContain("refund");
        });
    }

    @Then("only the tourist's booking for the trip {string} is cancelled and refunded")
    public void onlyTheBookingForTheTripIsCancelledAndRefunded(String title) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
        Booking booking = bookingsByTrip.get(title);
        assertThat(bookingStateOf(booking)).isEqualTo(BookingState.CANCELLED);
        assertThat(gateway.refunds()).extracting(RecordingPaymentGateway.Refund::bookingId)
                .containsExactly(booking.getId());
    }

    @Then("the tourist's booking for the trip {string} stays {word}")
    public void theBookingForTheTripStays(String title, String state) {
        assertThat(bookingStateOf(bookingsByTrip.get(title))).isEqualTo(BookingState.valueOf(state));
    }

    @Then("the action is rejected")
    public void theActionIsRejected() {
        assertThat(common.response().statusCode()).isEqualTo(422);
    }

    @Then("the action is denied")
    public void theActionIsDenied() {
        assertThat(common.response().statusCode()).isEqualTo(403);
    }

    @Then("the trip {string} stays as it was")
    public void theTripStaysAsItWas(String title) {
        Trip trip = trip(title);
        assertThat(trip.getCapacity()).isEqualTo(snapshot.getCapacity());
        assertThat(trip.getScheduledStart()).isEqualTo(snapshot.getScheduledStart());
        assertThat(stateOf(trip)).isEqualTo(stateOf(snapshot));
    }

    // ---------------------------------------------------------------------------------------------------------------

    /** The trip of this scenario with this title, as it is now in the database (also for SCRUM-57's steps). */
    public Trip trip(String title) {
        UUID id = tripIdsByTitle.get(title);
        if (id == null) {
            throw new IllegalArgumentException("No trip titled " + title + " in this scenario");
        }
        return repositories.trips().findById(id).orElseThrow();
    }

    private TripState stateOf(Trip trip) {
        return repositories.tripStatuses().findById(trip.getStatus().getId()).orElseThrow().getStatus();
    }

    private BookingState bookingStateOf(Booking booking) {
        Booking saved = repositories.bookings().findById(booking.getId()).orElseThrow();
        return repositories.bookingStatuses().findById(saved.getStatus().getId()).orElseThrow().getStatus();
    }

    private List<Notification> notificationsOf(Tourist tourist) {
        return repositories.notifications().findByUserIdOrderByCreatedAtDesc(tourist.getUserId());
    }

    private Vehicle vehicle(Trip trip, String code) {
        Vehicle vehicle = TestData.vehicle(trip.getCompany(), trip.getHub());
        vehicle.setCode(code);
        vehicle.setType(repositories.vehicleTypes().findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        return repositories.vehicles().save(vehicle);
    }

    private Driver driver(Trip trip, String fullName) {
        Driver driver = TestData.driverWithUniqueLicence(trip.getCompany());
        String[] names = fullName.split(" ", 2);
        driver.setFname(names[0]);
        driver.setLname(names[1]);
        return repositories.drivers().save(driver);
    }

    private Tourist tourist() {
        User user = repositories.users().save(TestData.user());
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        touristUserIds.add(user.getId());
        return repositories.tourists().save(tourist);
    }

    /** A booking made 5 minutes ago, so an unpaid one still holds its seats; paid with this method, if any. */
    private Booking booking(Trip trip, Tourist tourist, int seats, BookingState state, PaymentMethodType payment,
            Itinerary itinerary) {
        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setTourist(tourist);
        booking.setSeats(seats);
        booking.setPrice(trip.getPrice().multiply(BigDecimal.valueOf(seats)));
        booking.setStatus(repositories.bookingStatuses().findByStatus(state).orElseThrow());
        booking.setCreatedAt(Instant.parse("2026-12-01T08:55:00Z"));
        booking.setItinerary(itinerary);
        Booking saved = repositories.bookings().save(booking);
        if (payment != null) {
            Payment paid = new Payment();
            paid.setMethod(repositories.paymentMethods().findByMethod(payment).orElseThrow());
            paid.setAmount(saved.getPrice());
            paid.setTourist(tourist);
            repositories.payments().save(paid);
            PaymentAlloc allocation = new PaymentAlloc();
            allocation.setPayment(paid);
            allocation.setBooking(saved);
            allocation.setAmount(saved.getPrice());
            allocation.setCompany(trip.getCompany());
            repositories.paymentAllocs().save(allocation);
        }
        return saved;
    }

    private Map<String, Object> changes(Trip trip, String start, String end, int capacity, BigDecimal price) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", trip.getTitle());
        body.put("hubId", trip.getHub().getId().toString());
        body.put("route", List.of(stop("Canal Central", 40.6411, -8.6536), stop("Costa Nova", 40.6119, -8.7517)));
        body.put("scheduledStart", start);
        body.put("scheduledEnd", end);
        body.put("capacity", capacity);
        body.put("pricePerSeat", price);
        return body;
    }

    private static Map<String, Object> stop(String name, double latitude, double longitude) {
        Map<String, Object> stop = new LinkedHashMap<>();
        stop.put("name", name);
        stop.put("latitude", latitude);
        stop.put("longitude", longitude);
        return stop;
    }

    /** A request as another person, a tourist: their token replaces the logged-in operator's for this request only. */
    private RequestSpecification asAnotherTourist() {
        return given()
                .config(RestAssured.config().headerConfig(
                        HeaderConfig.headerConfig().overwriteHeadersWithName(HttpHeaders.AUTHORIZATION)))
                .header(HttpHeaders.AUTHORIZATION, common.anotherTouristAuthorization());
    }
}
