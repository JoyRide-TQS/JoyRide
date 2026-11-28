package ua.tqs.joyride.bdd.tourist;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.config.HeaderConfig;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ua.tqs.joyride.bdd.CommonSteps;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.support.MutableClock;

/**
 * Steps of tourist/book_seats.feature (SCRUM-59). They drive the REST API, like the web UI will:
 * <ul>
 *   <li>{@code POST /api/v1/bookings} with {@code {"tripId": "...", "seats": n}} books seats for the logged-in
 *   tourist: 201 with a {@code Location} header and the booking; 400 for fewer than 1 seat; 422 when a business rule
 *   refuses it (no seats left, BR11; less than 30 minutes before departure, BR12; more seats than the vehicle type
 *   allows per person, BR33; already a pending booking on the trip), with the reason in {@code detail}.</li>
 *   <li>{@code GET /api/v1/bookings/{id}} answers the tourist's own booking.</li>
 *   <li>{@code PATCH /api/v1/bookings/{id}} with {@code {"seats": n}} (the new total) adds seats to the tourist's own
 *   {@code PENDING_PAYMENT} booking: 200 with the booking, its price recalculated and its time to pay unchanged; 422
 *   when the added seats break a rule (BR11, BR33) or the booking is already paid (the tourist then cancels it and
 *   books again).</li>
 * </ul>
 * A booking has {@code id}, {@code tripId}, {@code seats}, {@code price}, {@code status} and {@code expiresAt}
 * (the end of the 15 minutes to pay it, BR15); its code is only created when the payment confirms it.
 * The seats left are read from the trip search ({@code GET /api/v1/trips}), as the tourist sees them.
 * Saved data is deleted by {@link CommonSteps#tearDown()}.
 */
public class BookingSteps {

    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String TRIPS = "/api/v1/trips";

    /** BR15: time a tourist has to pay a booking. */
    private static final Duration TIME_TO_PAY = Duration.ofMinutes(15);

    /** Trips of these scenarios leave well after the booking cutoff (BR12), unless the scenario says otherwise. */
    private static final Duration TRIP_STARTS_IN = Duration.ofHours(2);
    private static final BigDecimal DEFAULT_PRICE = new BigDecimal("10.00");

    private final CommonSteps common;
    private final TripSearchSteps tripSearch;
    private final MutableClock clock;
    private final JdbcTemplate jdbc;

    private Trip thisTrip;
    private String bookingId;
    private int bookedSeats;
    private int requestedSeats;
    private Instant bookedAt;
    private List<Response> simultaneousResponses;

    public BookingSteps(CommonSteps common, TripSearchSteps tripSearch, MutableClock clock, JdbcTemplate jdbc) {
        this.common = common;
        this.tripSearch = tripSearch;
        this.clock = clock;
        this.jdbc = jdbc;
    }

    @ParameterType("MOLICEIRO|TUKTUK|KART|TOURIST_TRAIN")
    public VehicleCategory vehicleType(String name) {
        return VehicleCategory.valueOf(name);
    }

    @ParameterType("created|refused")
    public String bookingResult(String result) {
        return result;
    }

    @ParameterType("accepted|refused")
    public String changeResult(String result) {
        return result;
    }

    /** "15:01": minutes and seconds after the booking was made. */
    @ParameterType("\\d{2}:\\d{2}")
    public Duration afterBooking(String time) {
        String[] parts = time.split(":");
        return Duration.ofMinutes(Long.parseLong(parts[0])).plusSeconds(Long.parseLong(parts[1]));
    }

    // ----- Given -----

    @Given("a trip with {int} seat(s) left")
    public void aTripWithSeatsLeft(int seatsLeft) {
        thisTrip = trip(VehicleCategory.MOLICEIRO, TRIP_STARTS_IN, DEFAULT_PRICE, seatsLeft);
    }

    @Given("a trip with {int} seats left at {bigdecimal} per seat")
    public void aTripWithSeatsLeftAtPrice(int seatsLeft, BigDecimal price) {
        thisTrip = trip(VehicleCategory.MOLICEIRO, TRIP_STARTS_IN, price, seatsLeft);
    }

    @Given("a trip with {int} seats left that departs in {timeUntil}")
    public void aTripWithSeatsLeftThatDepartsIn(int seatsLeft, Duration timeUntil) {
        thisTrip = trip(VehicleCategory.MOLICEIRO, timeUntil, DEFAULT_PRICE, seatsLeft);
    }

    @Given("a {vehicleType} trip with {int} seats left")
    public void aVehicleTypeTripWithSeatsLeft(VehicleCategory vehicleType, int seatsLeft) {
        thisTrip = trip(vehicleType, TRIP_STARTS_IN, DEFAULT_PRICE, seatsLeft);
    }

    @Given("I booked {int} seats on this trip")
    @When("I book {int} seats on this trip")
    public void iBookedSeatsOnThisTrip(int seats) {
        iBook(seats);
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(201);
        bookingId = common.response().path("id");
        bookedSeats = seats;
    }

    @Given("{int} minutes have passed")
    public void minutesHavePassed(int minutes) {
        clock.setInstant(clock.instant().plus(Duration.ofMinutes(minutes)));
    }

    /** Stands in for the payment, which is another story: the booking becomes CONFIRMED. */
    @Given("I paid it")
    public void iPaidIt() {
        jdbc.update("""
                update booking set status_id = (select id from booking_status where status = 'CONFIRMED')
                where id = ?
                """, UUID.fromString(bookingId));
    }

    // ----- When -----

    @When("I book {int} seat(s)")
    public void iBook(int seats) {
        bookedAt = clock.instant();
        common.setResponse(given().contentType(ContentType.JSON)
                .body(Map.of("tripId", thisTrip.getId().toString(), "seats", seats))
                .when().post(BOOKINGS));
    }

    @When("I add {int} seat(s) to my booking")
    public void iAddSeatsToMyBooking(int added) {
        requestedSeats = bookedSeats + added;
        common.setResponse(given().contentType(ContentType.JSON)
                .body(Map.of("seats", requestedSeats))
                .when().patch(BOOKINGS + "/" + bookingId));
    }

    /** Two other tourists ask for the last seat at once: both requests are released together. */
    @When("two tourists book the last seat at the same time")
    public void twoTouristsBookTheLastSeatAtTheSameTime() throws Exception {
        List<String> authorizations = List.of(common.anotherTouristAuthorization(),
                common.anotherTouristAuthorization());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(authorizations.size());
        try {
            List<Future<Response>> pending = authorizations.stream()
                    .map(authorization -> executor.submit((Callable<Response>) () -> {
                        start.await();
                        return bookAs(authorization, 1);
                    }))
                    .toList();
            start.countDown();
            simultaneousResponses = pending.stream().map(BookingSteps::await).toList();
        } finally {
            executor.shutdownNow();
        }
    }

    // ----- Then -----

    @Then("a booking is created as PENDING_PAYMENT with a price of {bigdecimal}")
    public void aBookingIsCreatedAsPendingPayment(BigDecimal price) {
        assertCreated(common.response());
        assertThat(common.response().<String>path("status")).isEqualTo("PENDING_PAYMENT");
        assertThat(new BigDecimal(common.response().path("price").toString())).isEqualByComparingTo(price);
    }

    @Then("the trip shows {int} seat(s) left")
    public void theTripShowsSeatsLeft(int seatsLeft) {
        assertThat(seatsLeftOfThisTrip()).isEqualTo(seatsLeft);
    }

    @Then("the booking is {bookingResult}")
    public void theBookingIs(String result) {
        Response response = common.response();
        if ("created".equals(result)) {
            assertCreated(response);
        } else {
            assertThat(response.statusCode()).as(response.asString()).isIn(400, 422);
            assertThat(response.<String>path("detail")).isNotBlank();
        }
    }

    @Then("exactly one booking succeeds and the other is refused with {string}")
    public void exactlyOneBookingSucceeds(String message) {
        List<Response> created = simultaneousResponses.stream().filter(r -> r.statusCode() == 201).toList();
        List<Response> refused = simultaneousResponses.stream().filter(r -> r.statusCode() != 201).toList();

        assertThat(created).hasSize(1);
        assertThat(refused).hasSize(1);
        assertThat(refused.get(0).statusCode()).isEqualTo(422);
        assertThat(refused.get(0).<String>path("detail")).containsIgnoringCase(message);
        assertThat(seatsLeftOfThisTrip()).isZero();
    }

    @Then("I have 15 minutes to pay the booking")
    public void iHave15MinutesToPayTheBooking() {
        Response booking = myBooking();
        assertThat(booking.<String>path("status")).isEqualTo("PENDING_PAYMENT");
        assertThat(Instant.parse(booking.path("expiresAt"))).isEqualTo(bookedAt.plus(TIME_TO_PAY));
    }

    @Then("at {afterBooking} the seats are still held")
    public void theSeatsAreStillHeld(Duration afterBooking) {
        clock.setInstant(bookedAt.plus(afterBooking));
        Response booking = myBooking();

        assertThat(booking.<String>path("status")).isEqualTo("PENDING_PAYMENT");
        assertThat(seatsLeftOfThisTrip()).isEqualTo(thisTrip.getCapacity() - 2 - booking.<Integer>path("seats"));
    }

    @Then("at {afterBooking} the booking is EXPIRED and the seats are released")
    public void theBookingIsExpired(Duration afterBooking) {
        clock.setInstant(bookedAt.plus(afterBooking));

        assertThat(myBooking().<String>path("status")).isEqualTo("EXPIRED");
        assertThat(seatsLeftOfThisTrip()).isEqualTo(thisTrip.getCapacity() - 2);
    }

    @Then("my booking has {int} seats, is PENDING_PAYMENT and costs {bigdecimal}")
    public void myBookingHas(int seats, BigDecimal price) {
        Response response = common.response();
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(200);
        Response booking = myBooking();
        assertThat(booking.<Integer>path("seats")).isEqualTo(seats);
        assertThat(booking.<String>path("status")).isEqualTo("PENDING_PAYMENT");
        assertThat(new BigDecimal(booking.path("price").toString())).isEqualByComparingTo(price);
    }

    /** BR15: adding seats does not give the tourist more time to pay. */
    @Then("the time to pay it has not changed")
    public void theTimeToPayItHasNotChanged() {
        assertThat(Instant.parse(myBooking().path("expiresAt"))).isEqualTo(bookedAt.plus(TIME_TO_PAY));
    }

    /** Accepted: the booking has the seats asked for. Refused: a reason is given and the booking is unchanged. */
    @Then("the change is {changeResult}")
    public void theChangeIs(String result) {
        Response response = common.response();
        if ("accepted".equals(result)) {
            assertThat(response.statusCode()).as(response.asString()).isEqualTo(200);
            assertThat(myBooking().<Integer>path("seats")).isEqualTo(requestedSeats);
        } else {
            assertThat(response.statusCode()).as(response.asString()).isEqualTo(422);
            assertThat(response.<String>path("detail")).isNotBlank();
            assertThat(myBooking().<Integer>path("seats")).isEqualTo(bookedSeats);
        }
    }

    @Then("my booking still has {int} seats")
    public void myBookingStillHas(int seats) {
        assertThat(myBooking().<Integer>path("seats")).isEqualTo(seats);
    }

    @Then("I have exactly one PENDING_PAYMENT booking for this trip")
    public void iHaveExactlyOnePendingBookingForThisTrip() {
        Integer pending = jdbc.queryForObject("""
                select count(*) from booking b
                join booking_status s on s.id = b.status_id
                where b.trip_id = ? and s.status = 'PENDING_PAYMENT'
                """, Integer.class, thisTrip.getId());
        assertThat(pending).isEqualTo(1);
        assertThat(myBooking().<String>path("status")).isEqualTo("PENDING_PAYMENT");
    }

    // ----- Helpers -----

    private Trip trip(VehicleCategory vehicleType, Duration startsIn, BigDecimal price, int seatsLeft) {
        return tripSearch.scheduledTrip(vehicleType, clock.instant().plus(startsIn), price, seatsLeft);
    }

    /** A booking request with this tourist's token instead of the logged-in tourist's one. */
    private Response bookAs(String authorization, int seats) {
        RequestSpecification request = given()
                .config(RestAssured.config().headerConfig(
                        HeaderConfig.headerConfig().overwriteHeadersWithName("Authorization")))
                .header("Authorization", authorization)
                .contentType(ContentType.JSON)
                .body(Map.of("tripId", thisTrip.getId().toString(), "seats", seats));
        return request.when().post(BOOKINGS);
    }

    private Response myBooking() {
        Response response = given().when().get(BOOKINGS + "/" + bookingId);
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(200);
        return response;
    }

    /** Seats left of this trip as the trip search shows them. */
    private int seatsLeftOfThisTrip() {
        List<Map<String, Object>> listed = given().when().get(TRIPS).jsonPath().getList("$");
        return listed.stream()
                .filter(trip -> thisTrip.getId().toString().equals(String.valueOf(trip.get("id"))))
                .map(trip -> (Integer) trip.get("seatsLeft"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("This trip is not listed in the trip search"));
    }

    private static void assertCreated(Response response) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(201);
        assertThat(response.getHeader("Location")).endsWith(BOOKINGS + "/" + response.path("id"));
    }

    private static Response await(Future<Response> response) {
        try {
            return response.get(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
