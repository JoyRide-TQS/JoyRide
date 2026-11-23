package ua.tqs.joyride.bdd.tourist;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.bdd.CommonSteps;
import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.support.MutableClock;

/**
 * Steps of tourist/book_build_itinerary.feature (SCRUM-60). They drive the REST API, like the web UI will. A tourist
 * has at most one draft itinerary, with one number of seats (the group) for all its trips:
 * <ul>
 *   <li>{@code POST /api/v1/itineraries} with {@code {"seats": n}} starts the draft: 201 with a {@code Location}
 *   header; 422 when the tourist already has a draft.</li>
 *   <li>{@code GET /api/v1/itineraries/draft} answers the draft (404 when there is none); {@code PATCH} with
 *   {@code {"seats": n}} changes the group size (422 when the group does not fit a trip, BR11 and BR33);
 *   {@code DELETE} discards it (204).</li>
 *   <li>{@code POST /api/v1/itineraries/draft/trips} with {@code {"tripId": "..."}} adds a trip;
 *   {@code PUT /api/v1/itineraries/draft/trips/{tripId}} with {@code {"tripId": "..."}} substitutes a trip in one
 *   step; {@code DELETE /api/v1/itineraries/draft/trips/{tripId}} removes one. Each answers 200 with the draft, or
 *   422 with the reason in {@code detail} when a rule refuses it (BR13: overlap, less than 15 minutes between two
 *   trips, more than 10 trips or more than 5 days; BR11, BR12 and BR33 for the group).</li>
 *   <li>{@code POST /api/v1/itineraries/draft/bookings} books the whole draft, all or nothing (BR14): 201 with the
 *   itinerary, now {@code BOOKED}, and one {@code PENDING_PAYMENT} booking per trip for the group (BR15); 422 when
 *   any trip cannot be booked, and then nothing is booked.</li>
 *   <li>{@code GET /api/v1/itineraries/{id}} answers one of the tourist's itineraries.</li>
 * </ul>
 * An itinerary has {@code id}, {@code status} ({@code DRAFT} or {@code BOOKED}), {@code seats}, {@code totalPrice}
 * and {@code trips}, in chronological order, each with {@code tripId}, {@code title} and {@code availability}
 * ({@code AVAILABLE}, or {@code CANCELLED}, {@code CLOSED} or {@code FULL} when it changed after it was added).
 * The seats left are read from the trip details ({@code GET /api/v1/trips/{id}}), as the tourist sees them.
 * Saved data is deleted by {@link #deleteItineraries()} and {@link CommonSteps#tearDown()}.
 */
public class ItinerarySteps {

    private static final String ITINERARIES = "/api/v1/itineraries";
    private static final String DRAFT = ITINERARIES + "/draft";
    private static final String TRIPS = "/api/v1/trips";

    /** BR15: time a tourist has to pay a booking. */
    private static final Duration TIME_TO_PAY = Duration.ofMinutes(15);

    /** Trips the steps create themselves (not in the Background table): what is not said about them does not matter. */
    private static final String OTHER_COMPANY = "Other Company";
    private static final Duration TRIP_LENGTH = Duration.ofHours(1);
    private static final Duration GAP_BETWEEN_TRIPS = Duration.ofMinutes(30);
    private static final BigDecimal PRICE = new BigDecimal("10.00");
    private static final int SEATS_LEFT = 10;

    private final CommonSteps common;
    private final TripSearchSteps tripSearch;
    private final MutableClock clock;
    private final JdbcTemplate jdbc;

    private final Map<String, Trip> tripsByTitle = new HashMap<>();
    /** The trips added to the draft, in the order they were added. */
    private final List<Trip> addedTrips = new ArrayList<>();
    private Trip lastTripAsked;
    private int groupSize;
    private int requestedGroupSize;
    private String bookedItineraryId;

    public ItinerarySteps(CommonSteps common, TripSearchSteps tripSearch, MutableClock clock, JdbcTemplate jdbc) {
        this.common = common;
        this.tripSearch = tripSearch;
        this.clock = clock;
        this.jdbc = jdbc;
    }

    /** Itineraries point to users and trips, and bookings to itineraries: they go before CommonSteps' clean-up. */
    @After(value = "@SCRUM-60", order = 20000)
    public void deleteItineraries() {
        jdbc.update("delete from booking");
        jdbc.update("delete from itinerary_trip");
        jdbc.update("delete from itinerary");
    }

    /** {@code "Beach train", "Morning canal" and "Old town tuktuk"}: titles of trips in the Background table. */
    @ParameterType("(\"[^\"]+\"(?:(?:, | and )\"[^\"]+\")*)")
    public List<String> tripTitles(String list) {
        return Arrays.stream(list.split("\"(?:, | and )\""))
                .map(title -> title.replace("\"", ""))
                .toList();
    }

    @ParameterType("added|refused")
    public String tripResult(String result) {
        return result;
    }

    @ParameterType("AVAILABLE|CANCELLED|CLOSED|FULL")
    public String availability(String availability) {
        return availability;
    }

    /** "22:00": a time of day, in Portuguese time. */
    @ParameterType("\\d{2}:\\d{2}")
    public LocalTime timeOfDay(String time) {
        return LocalTime.parse(time);
    }

    // ----- Given -----

    @Given("these trips are scheduled:")
    public void theseTripsAreScheduled(List<Map<String, String>> rows) {
        for (Map<String, String> row : rows) {
            String title = row.get("title");
            tripsByTitle.put(title, tripSearch.scheduledTrip(title, row.get("company"),
                    VehicleCategory.valueOf(row.get("vehicle type")), Instant.parse(row.get("start")),
                    Instant.parse(row.get("end")), new BigDecimal(row.get("price")),
                    Integer.parseInt(row.get("seats left"))));
        }
    }

    @Given("I start an itinerary for {int} person/people")
    public void iStartAnItineraryFor(int seats) {
        common.setResponse(given().contentType(ContentType.JSON)
                .body(Map.of("seats", seats))
                .when().post(ITINERARIES));
        if (common.response().statusCode() == 201) {
            groupSize = seats;
            addedTrips.clear();
        }
    }

    @Given("my itinerary for {int} person/people has the trip(s) {tripTitles}")
    public void myItineraryHasTheTrips(int seats, List<String> titles) {
        iStartAnItineraryFor(seats);
        assertStatus(common.response(), 201);
        iAddTheTrips(titles);
        assertStatus(common.response(), 200);
    }

    @Given("my itinerary for {int} person/people has {int} trips, one after another")
    public void myItineraryHasTripsOneAfterAnother(int seats, int count) {
        iStartAnItineraryFor(seats);
        assertStatus(common.response(), 201);
        for (int i = 0; i < count; i++) {
            iAddAnotherTrip();
            assertStatus(common.response(), 200);
        }
    }

    @Given("I booked an itinerary for {int} person/people with the trip(s) {tripTitles}")
    public void iBookedAnItinerary(int seats, List<String> titles) {
        myItineraryHasTheTrips(seats, titles);
        iBookTheItinerary();
        assertStatus(common.response(), 201);
        bookedItineraryId = common.response().path("id");
    }

    /** Other tourists book (and pay) the other seats of the trip. */
    @Given("only {int} seat(s) is/are left on {string}")
    public void onlySeatsAreLeftOn(int seatsLeft, String title) {
        Trip trip = trip(title);
        tripSearch.bookedByOthers(trip, seatsLeftOn(trip) - seatsLeft);
        assertThat(seatsLeftOn(trip)).isEqualTo(seatsLeft);
    }

    /** The operator cancels the trip after the tourist added it. */
    @Given("{string} is cancelled")
    public void tripIsCancelled(String title) {
        jdbc.update("""
                update trip set status_id = (select id from trip_status where status = 'CANCELLED')
                where id = ?
                """, trip(title).getId());
    }

    /** Bookings close 30 minutes before departure (BR12). */
    @Given("it is {int} minutes before {string}")
    public void itIsMinutesBefore(int minutes, String title) {
        clock.setInstant(trip(title).getScheduledStart().minus(Duration.ofMinutes(minutes)));
    }

    // ----- When -----

    @When("I add the trip(s) {tripTitles}")
    public void iAddTheTrips(List<String> titles) {
        titles.forEach(title -> add(trip(title)));
    }

    @When("I add a trip that starts {int} second(s) before {string} ends")
    public void iAddATripThatStartsBeforeEnds(int seconds, String title) {
        add(newTrip(trip(title).getScheduledEnd().minusSeconds(seconds)));
    }

    @When("I add a trip that starts {timeUntil} after {string} ends")
    public void iAddATripThatStartsAfterEnds(Duration gap, String title) {
        add(newTrip(trip(title).getScheduledEnd().plus(gap)));
    }

    /** A new trip that starts 30 minutes after the last trip added (or tomorrow at 09:00 for the first one). */
    @When("I add another trip")
    public void iAddAnotherTrip() {
        Instant start = addedTrips.isEmpty()
                ? clock.instant().plus(Duration.ofDays(1))
                : addedTrips.getLast().getScheduledEnd().plus(GAP_BETWEEN_TRIPS);
        add(newTrip(start));
    }

    /** Day 1 is the day of the itinerary's first trip. */
    @When("I add a trip on day {int} of my itinerary, at {timeOfDay}")
    public void iAddATripOnDay(int day, LocalTime time) {
        LocalDate firstDay = addedTrips.stream()
                .map(Trip::getScheduledStart)
                .min(Instant::compareTo)
                .orElseThrow()
                .atZone(ClockConfig.PLATFORM_ZONE)
                .toLocalDate();
        add(newTrip(ZonedDateTime.of(firstDay.plusDays(day - 1L), time, ClockConfig.PLATFORM_ZONE).toInstant()));
    }

    @When("I change my itinerary to {int} people")
    public void iChangeMyItineraryTo(int seats) {
        common.setResponse(given().contentType(ContentType.JSON)
                .body(Map.of("seats", seats))
                .when().patch(DRAFT));
        requestedGroupSize = seats;
    }

    @When("I remove {string}")
    public void iRemove(String title) {
        common.setResponse(given().when().delete(DRAFT + "/trips/" + trip(title).getId()));
    }

    @When("I substitute {string} by {string}")
    public void iSubstitute(String title, String substitute) {
        common.setResponse(given().contentType(ContentType.JSON)
                .body(Map.of("tripId", trip(substitute).getId().toString()))
                .when().put(DRAFT + "/trips/" + trip(title).getId()));
    }

    @When("I discard the itinerary")
    public void iDiscardTheItinerary() {
        common.setResponse(given().when().delete(DRAFT));
    }

    @When("I open my itinerary")
    public void iOpenMyItinerary() {
        common.setResponse(given().when().get(DRAFT));
    }

    @When("I book the itinerary")
    public void iBookTheItinerary() {
        common.setResponse(given().when().post(DRAFT + "/bookings"));
    }

    // ----- Then -----

    @Then("my itinerary lists {tripTitles} in this order")
    public void myItineraryListsInThisOrder(List<String> titles) {
        assertThat(myDraft().jsonPath().getList("trips.title", String.class)).containsExactlyElementsOf(titles);
    }

    @Then("its total price is {bigdecimal}")
    public void itsTotalPriceIs(BigDecimal total) {
        assertThat(new BigDecimal(myDraft().path("totalPrice").toString())).isEqualByComparingTo(total);
    }

    @Then("my itinerary has {int} trip(s)")
    public void myItineraryHasTrips(int count) {
        assertThat(myDraft().jsonPath().getList("trips")).hasSize(count);
    }

    /** Added: the draft has the trip. Refused: a reason is given and the draft does not have it. */
    @Then("the trip is {tripResult}")
    public void theTripIs(String result) {
        Response response = common.response();
        if ("added".equals(result)) {
            assertStatus(response, 200);
            assertThat(tripIdsOfMyDraft()).contains(lastTripAsked.getId().toString());
        } else {
            assertRefused(response);
            assertThat(tripIdsOfMyDraft()).doesNotContain(lastTripAsked.getId().toString());
        }
    }

    @Then("the trip is refused with {string}")
    public void theTripIsRefusedWith(String reason) {
        theTripIs("refused");
        assertThat(common.response().<String>path("detail")).containsIgnoringCase(reason);
    }

    /** Accepted: the draft is for the new group. Refused: a reason is given and the draft keeps its group. */
    @Then("the new group size is {changeResult}")
    public void theNewGroupSizeIs(String result) {
        Response response = common.response();
        if ("accepted".equals(result)) {
            assertStatus(response, 200);
            assertThat(myDraft().<Integer>path("seats")).isEqualTo(requestedGroupSize);
        } else {
            assertRefused(response);
            assertThat(myDraft().<Integer>path("seats")).isEqualTo(groupSize);
        }
    }

    @Then("I have no draft itinerary")
    public void iHaveNoDraftItinerary() {
        assertThat(common.response().statusCode()).as(common.response().asString()).isIn(200, 204);
        assertStatus(given().when().get(DRAFT), 404);
    }

    @Then("{string} is shown as {availability}")
    public void tripIsShownAs(String title, String availability) {
        Response draft = common.response();
        assertStatus(draft, 200);
        List<Map<String, Object>> trips = draft.jsonPath().getList("trips");
        assertThat(trips)
                .filteredOn(trip -> trip(title).getId().toString().equals(String.valueOf(trip.get("tripId"))))
                .singleElement()
                .satisfies(trip -> assertThat(trip.get("availability")).isEqualTo(availability));
    }

    @Then("booking the itinerary is refused")
    public void bookingTheItineraryIsRefused() {
        iBookTheItinerary();
        theItineraryBookingIsRefused();
        noneOfMyItinerarysTripsIsBooked();
    }

    @Then("I can book the itinerary")
    public void iCanBookTheItinerary() {
        assertStatus(common.response(), 200);
        iBookTheItinerary();
        assertStatus(common.response(), 201);
        assertThat(common.response().<String>path("status")).isEqualTo("BOOKED");
    }

    @Then("the itinerary booking is refused")
    public void theItineraryBookingIsRefused() {
        assertRefused(common.response());
        assertThat(myDraft().<String>path("status")).isEqualTo("DRAFT");
    }

    /** Only the logged-in tourist books in these scenarios: the other tourists' bookings have no tourist. */
    @Then("none of my itinerary's trips is booked")
    public void noneOfMyItinerarysTripsIsBooked() {
        Integer mine = jdbc.queryForObject("select count(*) from booking where tourist_id is not null",
                Integer.class);
        assertThat(mine).isZero();
    }

    @Then("{string} has {int} seat(s) left")
    public void tripHasSeatsLeft(String title, int seatsLeft) {
        assertThat(seatsLeftOn(trip(title))).isEqualTo(seatsLeft);
    }

    @Then("my itinerary is BOOKED")
    public void myItineraryIsBooked() {
        Response response = common.response();
        assertStatus(response, 201);
        String id = response.path("id");
        assertThat(response.getHeader("Location")).endsWith(ITINERARIES + "/" + id);
        assertThat(itinerary(id).<String>path("status")).isEqualTo("BOOKED");
        bookedItineraryId = id;
    }

    @Then("each of its trips has one PENDING_PAYMENT booking of {int} seats, with 15 minutes to pay")
    public void eachOfItsTripsHasOnePendingBooking(int seats) {
        List<Map<String, Object>> bookings = jdbc.queryForList(
                "select id, trip_id from booking where itinerary_id = ?", UUID.fromString(bookedItineraryId));

        assertThat(bookings).map(booking -> booking.get("trip_id"))
                .containsExactlyInAnyOrderElementsOf(addedTrips.stream().map(Trip::getId).toList());
        for (Map<String, Object> row : bookings) {
            Response booking = given().when().get("/api/v1/bookings/" + row.get("id"));
            assertStatus(booking, 200);
            assertThat(booking.<String>path("status")).isEqualTo("PENDING_PAYMENT");
            assertThat(booking.<Integer>path("seats")).isEqualTo(seats);
            assertThat(Instant.parse(booking.path("expiresAt"))).isEqualTo(clock.instant().plus(TIME_TO_PAY));
        }
    }

    @Then("a draft itinerary for {int} people is created")
    public void aDraftItineraryIsCreated(int seats) {
        Response response = common.response();
        assertStatus(response, 201);
        assertThat(response.getHeader("Location")).endsWith(ITINERARIES + "/" + response.path("id"));
        Response draft = myDraft();
        assertThat(draft.<String>path("status")).isEqualTo("DRAFT");
        assertThat(draft.<Integer>path("seats")).isEqualTo(seats);
        assertThat(draft.<String>path("id")).isNotEqualTo(bookedItineraryId);
    }

    @Then("my booked itinerary is still BOOKED")
    public void myBookedItineraryIsStillBooked() {
        assertThat(itinerary(bookedItineraryId).<String>path("status")).isEqualTo("BOOKED");
    }

    @Then("my draft itinerary is for {int} people")
    public void myDraftItineraryIsFor(int seats) {
        assertThat(myDraft().<Integer>path("seats")).isEqualTo(seats);
    }

    // ----- Helpers -----

    private Trip trip(String title) {
        Trip trip = tripsByTitle.get(title);
        assertThat(trip).as("Trip \"%s\" of the Background", title).isNotNull();
        return trip;
    }

    /** A new trip, one hour long, of another company, with 10 seats left. */
    private Trip newTrip(Instant start) {
        return tripSearch.scheduledTrip("Trip at " + start, OTHER_COMPANY, VehicleCategory.MOLICEIRO, start,
                start.plus(TRIP_LENGTH), PRICE, SEATS_LEFT);
    }

    private void add(Trip trip) {
        lastTripAsked = trip;
        common.setResponse(given().contentType(ContentType.JSON)
                .body(Map.of("tripId", trip.getId().toString()))
                .when().post(DRAFT + "/trips"));
        if (common.response().statusCode() == 200) {
            addedTrips.add(trip);
        }
    }

    private Response myDraft() {
        Response draft = given().when().get(DRAFT);
        assertStatus(draft, 200);
        return draft;
    }

    private Response itinerary(String id) {
        Response itinerary = given().when().get(ITINERARIES + "/" + id);
        assertStatus(itinerary, 200);
        return itinerary;
    }

    private List<String> tripIdsOfMyDraft() {
        return myDraft().jsonPath().getList("trips.tripId", String.class);
    }

    private int seatsLeftOn(Trip trip) {
        Response details = given().when().get(TRIPS + "/" + trip.getId());
        assertStatus(details, 200);
        return details.path("seatsLeft");
    }

    private static void assertStatus(Response response, int status) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(status);
    }

    private static void assertRefused(Response response) {
        assertStatus(response, 422);
        assertThat(response.<String>path("detail")).isNotBlank();
    }
}
