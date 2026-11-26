package ua.tqs.joyride.bdd.tourist;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.service.tourist.RefundPolicy;
import ua.tqs.joyride.support.MutableClock;
import ua.tqs.joyride.support.StripeWebhooks;

/**
 * Steps of tourist/cancel_bookings.feature (SCRUM-61). They drive the REST API, like the web UI will; bookings are
 * paid as in SCRUM-62 (the payment is started, then Stripe's success is posted as a signed webhook), with the
 * {@code FakePaymentGatewayAdapter}, so no request leaves the test.
 * <ul>
 *   <li>{@code POST /api/v1/bookings/{id}/cancellation} cancels the tourist's own booking: a single trip or one trip
 *   of an itinerary, paid ({@code CONFIRMED}) or not ({@code PENDING_PAYMENT}). 200 with the cancellation; 422 with
 *   the reason in {@code detail} when the booking is already cancelled, completed or expired, or its trip already
 *   started.</li>
 *   <li>{@code POST /api/v1/itineraries/{id}/cancellation} cancels every booking of the tourist's itinerary that is
 *   not cancelled yet; the itinerary becomes {@code CANCELLED}.</li>
 * </ul>
 * A cancellation is {@code {"bookings": [{"id", "status", "refundPercent", "refundAmount"}], "totalRefund"}}. A paid
 * booking is refunded by BR16 (100% from 24h before the trip, 50% from 2h, nothing after), rounded down to the cent;
 * an unpaid one is not refunded. Refunds are read from the {@code refund} table (one row per refunded booking,
 * migration {@code booking_cancellation}), as the tourist does not see them; a 0% refund saves no row. Saved data is
 * deleted by {@link #deleteCancellations()} and {@link ua.tqs.joyride.bdd.CommonSteps#tearDown()}.
 */
public class CancelSteps {

    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String ITINERARIES = "/api/v1/itineraries";
    private static final String TRIPS = "/api/v1/trips";

    private static final BigDecimal PRICE = new BigDecimal("20.00");
    private static final int SEATS_LEFT = 10;
    private static final Duration TRIP_LENGTH = Duration.ofHours(1);

    /** Single bookings leave in a few days, well over BR16's 24 hours, unless the step moves the clock. */
    private static final Duration TRIP_STARTS_IN = Duration.ofDays(3);

    /** AC3 and the cart: two trips, both far enough to be refunded in full. */
    private static final List<PlannedTrip> TWO_TRIPS = List.of(
            new PlannedTrip("Ria at dawn", "Ria Tours", Duration.ofDays(2), new BigDecimal("10.00"), 100),
            new PlannedTrip("Old town by tuk-tuk", "Tuk Aveiro", Duration.ofDays(2).plusHours(2),
                    new BigDecimal("20.00"), 100));

    /** AC4: the itinerary is cancelled this long after it was booked... */
    private static final Duration ITINERARY_CANCELLED_AFTER = Duration.ofHours(4);

    /** ...so its trips leave 1h30 (0%), 23h (50%, of 3.33: 1.66, rounded down) and 31h (100%) after that. */
    private static final List<PlannedTrip> ONE_TRIP_PER_RULE = List.of(
            new PlannedTrip("Sunset on the ria", "Ria Tours", Duration.ofMinutes(5 * 60 + 30),
                    new BigDecimal("5.00"), 0),
            new PlannedTrip("Old town by tuk-tuk", "Tuk Aveiro", Duration.ofHours(27), new BigDecimal("3.33"), 50),
            new PlannedTrip("Costa Nova beaches", "Costa Nova Go", Duration.ofHours(35), new BigDecimal("20.00"),
                    100));

    private static final Pattern NOTICE = Pattern.compile("(\\d+)h(?: (\\d+)min)?");

    private final TripSearchSteps tripSearch;
    private final PaymentSteps payments;
    private final MutableClock clock;
    private final JdbcTemplate jdbc;

    private String bookingId;
    private Instant tripStart;
    private BigDecimal paid;
    private String itineraryId;
    private final List<ItineraryBooking> itinerary = new ArrayList<>();
    private ItineraryBooking cancelledTrip;
    private Response cancellation;
    private String cancelledTripId;
    private int seatsLeftBefore;
    private final Map<String, Response> refusals = new LinkedHashMap<>();

    public CancelSteps(TripSearchSteps tripSearch, PaymentSteps payments, MutableClock clock, JdbcTemplate jdbc) {
        this.tripSearch = tripSearch;
        this.payments = payments;
        this.clock = clock;
        this.jdbc = jdbc;
    }

    /** Refunds and payments point to bookings, and bookings to itineraries: before CommonSteps' clean-up. */
    @After(value = "@SCRUM-61", order = 20000)
    public void deleteCancellations() {
        jdbc.update("delete from refund");
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
        jdbc.update("delete from booking");
        jdbc.update("delete from itinerary_trip");
        jdbc.update("delete from itinerary");
    }

    /** How long before the trip, as in the feature: "24h", "23h 59min". */
    @ParameterType("\\d+h(?: \\d+min)?")
    public Duration notice(String text) {
        Matcher matcher = NOTICE.matcher(text);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Not a time before the trip: " + text);
        }
        Duration notice = Duration.ofHours(Long.parseLong(matcher.group(1)));
        return matcher.group(2) == null ? notice : notice.plusMinutes(Long.parseLong(matcher.group(2)));
    }

    // ----- Given -----

    @Given("a paid booking")
    public void aPaidBooking() {
        iPaid(PRICE);
    }

    @Given("I paid {bigdecimal}€")
    public void iPaid(BigDecimal amount) {
        paid = amount;
        bookingId = paidBooking(TRIP_STARTS_IN, amount);
    }

    @Given("I have a booking")
    public void iHaveABooking() {
        aPaidBooking();
    }

    /** "Booked" as the tourist says it: booked and paid, so its trips are CONFIRMED. */
    @Given("I have a booked itinerary with several trips")
    public void iHaveABookedItineraryWithSeveralTrips() {
        bookItinerary(TWO_TRIPS);
        payTheItinerary();
    }

    /** Booked, not paid yet: its trips are PENDING_PAYMENT, shown in the cart as one item. */
    @Given("I have an itinerary with several trips in my cart")
    public void iHaveAnItineraryWithSeveralTripsInMyCart() {
        bookItinerary(TWO_TRIPS);
    }

    @Given("I have an itinerary with several trips")
    public void iHaveAnItineraryWithSeveralTrips() {
        bookItinerary(ONE_TRIP_PER_RULE);
        payTheItinerary();
    }

    // ----- When -----

    @When("I cancel {notice} before the trip")
    public void iCancelBeforeTheTrip(Duration notice) {
        clock.setInstant(tripStart.minus(notice));
        cancellation = cancelBooking(bookingId);
    }

    /** The first trip of the itinerary. */
    @When("I cancel one trip")
    public void iCancelOneTrip() {
        cancelledTrip = itinerary.getFirst();
        cancellation = cancelBooking(cancelledTrip.bookingId());
    }

    @When("I cancel the itinerary")
    public void iCancelTheItinerary() {
        clock.setInstant(clock.instant().plus(ITINERARY_CANCELLED_AFTER));
        cancellation = given().when().post(ITINERARIES + "/" + itineraryId + "/cancellation");
    }

    /** The booking of "a PENDING_PAYMENT booking" (PaymentSteps); the seats left are read first. */
    @When("I cancel it")
    public void iCancelIt() {
        bookingId = payments.bookingId();
        cancelledTripId = myBooking(bookingId).path("tripId");
        seatsLeftBefore = seatsLeft(cancelledTripId);
        cancellation = cancelBooking(bookingId);
    }

    /**
     * The three cases, one after another: the booking of "I have a booking", cancelled once (accepted) and then
     * again; another paid booking, whose trip is over (COMPLETED); and a third, at the moment its trip starts.
     */
    @When("I cancel a booking already cancelled or completed, or a trip already started")
    public void iCancelABookingAlreadyCancelledOrCompletedOrATripAlreadyStarted() {
        assertStatus(cancelBooking(bookingId), 200);
        refusals.put(bookingId, cancelBooking(bookingId));

        String completed = paidBooking(TRIP_STARTS_IN.plusDays(1), PRICE);
        jdbc.update("""
                update booking set status_id = (select id from booking_status where status = 'COMPLETED')
                where id = ?
                """, UUID.fromString(completed));
        refusals.put(completed, cancelBooking(completed));

        String started = paidBooking(TRIP_STARTS_IN.plusDays(2), PRICE);
        clock.setInstant(tripStart);
        refusals.put(started, cancelBooking(started));
    }

    // ----- Then -----

    /** BR16, rounded down to the cent; the booking is CANCELLED and the refund is recorded. */
    @Then("I am refunded {int}%")
    public void iAmRefunded(int percent) {
        assertStatus(cancellation, 200);
        assertCancelled(bookingId, percent, refundOf(paid, percent));
        assertThat(decimal(cancellation.path("totalRefund"))).isEqualByComparingTo(refundOf(paid, percent));
    }

    /** All that was paid, 24h or more before the trip; never more (BR27). */
    @Then("a refund of {bigdecimal}€ is accepted \\(inside the time limit)")
    public void aRefundIsAcceptedInsideTheTimeLimit(BigDecimal amount) {
        cancellation = cancelBooking(bookingId);
        assertStatus(cancellation, 200);
        assertCancelled(bookingId, 100, amount);
        assertThat(refundedOfPayments()).as("refunded of the payment").isEqualByComparingTo(paid);
    }

    /**
     * No request asks for an amount (the tourist only cancels), so BR27 is checked on the rule the cancellation
     * uses: a refund of more than was paid is refused, and so is one cent more after the whole amount went back.
     */
    @Then("{bigdecimal}€ is refused")
    public void isRefused(BigDecimal amount) {
        BigDecimal refunded = refundedOfPayments();
        BigDecimal oneCent = new BigDecimal("0.01");

        assertThatThrownBy(() -> RefundPolicy.ensureWithinPaid(paid, BigDecimal.ZERO, amount))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> RefundPolicy.ensureWithinPaid(paid, refunded, oneCent))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(refundedOfPayments()).as("refunded of the payment").isEqualByComparingTo(paid);
    }

    @Then("only that trip is cancelled and refunded")
    public void onlyThatTripIsCancelledAndRefunded() {
        assertStatus(cancellation, 200);
        assertThat(cancellation.jsonPath().getList("bookings")).hasSize(1);
        PlannedTrip trip = cancelledTrip.trip();
        assertCancelled(cancelledTrip.bookingId(), trip.percent(), refundOf(trip.price(), trip.percent()));
    }

    /** The itinerary is still BOOKED, with the trips left. */
    @Then("the other trips stay CONFIRMED")
    public void theOtherTripsStayConfirmed() {
        for (ItineraryBooking other : otherTrips()) {
            assertThat(statusOf(other.bookingId())).as(other.trip().title()).isEqualTo("CONFIRMED");
            assertThat(refunded(other.bookingId())).as("refund of %s", other.trip().title()).isZero();
        }
        assertThat(itineraryStatus()).isEqualTo("BOOKED");
    }

    @Then("only that trip is cancelled, with no refund")
    public void onlyThatTripIsCancelledWithNoRefund() {
        assertStatus(cancellation, 200);
        assertThat(cancellation.jsonPath().getList("bookings")).hasSize(1);
        assertCancelled(cancelledTrip.bookingId(), 0, BigDecimal.ZERO);
        assertThat(paymentCount()).as("payments").isZero();
        for (ItineraryBooking other : otherTrips()) {
            assertThat(statusOf(other.bookingId())).as(other.trip().title()).isEqualTo("PENDING_PAYMENT");
        }
    }

    /** BR14 and BR25: one payment, of the trips left only; the cancelled trip is neither charged nor confirmed. */
    @Then("I can still pay the other trips in one step")
    public void iCanStillPayTheOtherTripsInOneStep() {
        BigDecimal charged = pay(ITINERARIES + "/" + itineraryId + "/payments");

        List<ItineraryBooking> others = otherTrips();
        assertThat(charged).as("amount charged")
                .isEqualByComparingTo(others.stream().map(other -> other.trip().price())
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
        for (ItineraryBooking other : others) {
            assertThat(statusOf(other.bookingId())).as(other.trip().title()).isEqualTo("CONFIRMED");
        }
        assertThat(statusOf(cancelledTrip.bookingId())).as("cancelled trip").isEqualTo("CANCELLED");
    }

    @Then("every booking in it is cancelled and each is refunded by its own time rule")
    public void everyBookingIsCancelledAndEachIsRefundedByItsOwnTimeRule() {
        assertStatus(cancellation, 200);
        assertThat(cancellation.jsonPath().getList("bookings")).hasSameSizeAs(itinerary);

        BigDecimal total = BigDecimal.ZERO;
        for (ItineraryBooking booked : itinerary) {
            PlannedTrip trip = booked.trip();
            BigDecimal refund = refundOf(trip.price(), trip.percent());
            assertCancelled(booked.bookingId(), trip.percent(), refund);
            total = total.add(refund);
        }
        assertThat(decimal(cancellation.path("totalRefund"))).as("total refund").isEqualByComparingTo(total);
        assertThat(itineraryStatus()).isEqualTo("CANCELLED");
    }

    /** Nothing was paid, so no payment and no refund; the booking's seats are free again. */
    @Then("it becomes CANCELLED with no refund and the seats are released")
    public void itBecomesCancelledWithNoRefundAndTheSeatsAreReleased() {
        assertStatus(cancellation, 200);
        assertCancelled(bookingId, 0, BigDecimal.ZERO);
        assertThat(paymentCount()).as("payments").isZero();
        int seats = myBooking(bookingId).path("seats");
        assertThat(seatsLeft(cancelledTripId)).as("seats left").isEqualTo(seatsLeftBefore + seats);
    }

    /** 422 with the reason; each booking keeps its status and only the first, accepted, cancellation refunded. */
    @Then("it is refused")
    public void itIsRefused() {
        assertThat(refusals).hasSize(3);
        refusals.values().forEach(response -> {
            assertStatus(response, 422);
            assertThat(response.<String>path("detail")).as("reason").isNotBlank();
        });

        List<String> ids = List.copyOf(refusals.keySet());
        assertThat(statusOf(ids.get(0))).as("already cancelled").isEqualTo("CANCELLED");
        assertThat(statusOf(ids.get(1))).as("completed").isEqualTo("COMPLETED");
        assertThat(statusOf(ids.get(2))).as("trip already started").isEqualTo("CONFIRMED");

        assertThat(refunded(ids.get(0))).as("refunded once, by the first cancellation").isEqualByComparingTo(PRICE);
        assertThat(refunded(ids.get(1))).as("completed").isZero();
        assertThat(refunded(ids.get(2))).as("trip already started").isZero();
    }

    // ----- Helpers -----

    /** A trip in its own company... */
    private record PlannedTrip(String title, String company, Duration startsIn, BigDecimal price, int percent) {
    }

    /** ...and the booking the itinerary made for it. */
    private record ItineraryBooking(PlannedTrip trip, String bookingId) {
    }

    /** One seat on a new trip leaving after {@code startsIn}, booked and paid: CONFIRMED. */
    private String paidBooking(Duration startsIn, BigDecimal price) {
        tripStart = clock.instant().plus(startsIn);
        Trip trip = tripSearch.scheduledTrip(VehicleCategory.MOLICEIRO, tripStart, price, SEATS_LEFT);
        Response booking = given().contentType(ContentType.JSON)
                .body(Map.of("tripId", trip.getId().toString(), "seats", 1))
                .when().post(BOOKINGS);
        assertStatus(booking, 201);
        String id = booking.path("id");

        pay(BOOKINGS + "/" + id + "/payments");
        assertThat(statusOf(id)).as("paid booking").isEqualTo("CONFIRMED");
        return id;
    }

    /** One person; the trips leave after the given times, from now. Booked, not paid. */
    private void bookItinerary(List<PlannedTrip> trips) {
        assertStatus(given().contentType(ContentType.JSON).body(Map.of("seats", 1)).when().post(ITINERARIES), 201);
        Instant bookedAt = clock.instant();
        Map<PlannedTrip, Trip> saved = new LinkedHashMap<>();
        for (PlannedTrip planned : trips) {
            Instant start = bookedAt.plus(planned.startsIn());
            Trip trip = tripSearch.scheduledTrip(planned.title(), planned.company(), VehicleCategory.MOLICEIRO,
                    start, start.plus(TRIP_LENGTH), planned.price(), SEATS_LEFT);
            assertStatus(given().contentType(ContentType.JSON)
                    .body(Map.of("tripId", trip.getId().toString()))
                    .when().post(ITINERARIES + "/draft/trips"), 200);
            saved.put(planned, trip);
        }

        Response booked = given().when().post(ITINERARIES + "/draft/bookings");
        assertStatus(booked, 201);
        itineraryId = booked.path("id");
        saved.forEach((planned, trip) -> itinerary.add(new ItineraryBooking(planned, jdbc.queryForObject(
                "select id from booking where trip_id = ? and itinerary_id = ?", UUID.class, trip.getId(),
                UUID.fromString(itineraryId)).toString())));
    }

    private void payTheItinerary() {
        pay(ITINERARIES + "/" + itineraryId + "/payments");
        itinerary.forEach(booked ->
                assertThat(statusOf(booked.bookingId())).as(booked.trip().title()).isEqualTo("CONFIRMED"));
    }

    /**
     * Starts the payment and plays Stripe accepting the card; returns the amount charged. Also used by
     * {@link DashboardSteps} to pay the bookings of the dashboard.
     */
    static BigDecimal pay(String path) {
        Response payment = given().contentType(ContentType.JSON).body(Map.of("method", "CARD")).when().post(path);
        assertStatus(payment, 201);
        BigDecimal amount = decimal(payment.path("amount"));
        String event = StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED, payment.path("id"),
                amount.movePointRight(2).longValueExact());
        Response webhook = PaymentSteps.sendWebhook(event);
        assertThat(webhook.statusCode()).as(webhook.asString()).isBetween(200, 299);
        return amount;
    }

    private static Response cancelBooking(String id) {
        return given().when().post(BOOKINGS + "/" + id + "/cancellation");
    }

    /** The booking in the cancellation, as the tourist sees it afterwards, and its refund in the database. */
    private void assertCancelled(String id, int percent, BigDecimal refund) {
        Map<String, Object> entry = cancellation.jsonPath().<Map<String, Object>>getList("bookings").stream()
                .filter(booking -> id.equals(booking.get("id")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Booking " + id + " is not in " + cancellation.asString()));
        assertThat(entry.get("status")).isEqualTo("CANCELLED");
        assertThat(entry.get("refundPercent")).as("refund percent").isEqualTo(percent);
        assertThat(decimal(entry.get("refundAmount"))).as("refund").isEqualByComparingTo(refund);
        assertThat(statusOf(id)).isEqualTo("CANCELLED");
        assertThat(refunded(id)).as("refund recorded").isEqualByComparingTo(refund);
    }

    private List<ItineraryBooking> otherTrips() {
        return itinerary.stream().filter(booked -> !booked.equals(cancelledTrip)).toList();
    }

    /** BR16, rounded down to the cent. */
    private static BigDecimal refundOf(BigDecimal price, int percent) {
        return price.multiply(BigDecimal.valueOf(percent)).divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
    }

    private static Response myBooking(String id) {
        Response booking = given().when().get(BOOKINGS + "/" + id);
        assertStatus(booking, 200);
        return booking;
    }

    private static String statusOf(String id) {
        return myBooking(id).path("status");
    }

    /** Seats left on the trip, as the trip search shows them. */
    private static int seatsLeft(String tripId) {
        List<Map<String, Object>> listed = given().when().get(TRIPS).jsonPath().getList("$");
        return listed.stream()
                .filter(trip -> tripId.equals(String.valueOf(trip.get("id"))))
                .map(trip -> (Integer) trip.get("seatsLeft"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("The trip is not listed in the trip search"));
    }

    private BigDecimal refunded(String id) {
        return jdbc.queryForObject("select coalesce(sum(amount), 0) from refund where booking_id = ?",
                BigDecimal.class, UUID.fromString(id));
    }

    /** Refunded in this scenario (the table is emptied after each one). */
    private BigDecimal refundedOfPayments() {
        return jdbc.queryForObject("select coalesce(sum(amount), 0) from refund", BigDecimal.class);
    }

    private int paymentCount() {
        Integer count = jdbc.queryForObject("select count(*) from payment", Integer.class);
        return count == null ? 0 : count;
    }

    private String itineraryStatus() {
        return jdbc.queryForObject("select status from itinerary where id = ?", String.class,
                UUID.fromString(itineraryId));
    }

    private static BigDecimal decimal(Object value) {
        return new BigDecimal(String.valueOf(value));
    }

    private static void assertStatus(Response response, int status) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(status);
    }
}
