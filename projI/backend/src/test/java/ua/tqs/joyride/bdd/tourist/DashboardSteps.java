package ua.tqs.joyride.bdd.tourist;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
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

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.support.MutableClock;
import ua.tqs.joyride.support.StripeWebhooks;

/**
 * Steps of tourist/tourist_dashboard.feature (SCRUM-68). They drive the REST API, like the web UI: bookings are
 * made and paid as in SCRUM-62 (the payment is started, then Stripe's answer is posted as a signed webhook, with the
 * {@code FakePaymentGatewayAdapter}) and cancelled as in SCRUM-61.
 * <p>
 * {@code GET /api/v1/dashboard} answers the tourist's dashboard in two parts:
 * <ul>
 *   <li>{@code bookings}: {@code active} (CONFIRMED) and {@code past} (COMPLETED) paid bookings, each with
 *   {@code id}, {@code itineraryId}, {@code payment} ({@code amount}, this booking's share; {@code method};
 *   {@code status}), {@code cancellable} and {@code refundPercentNow} (BR16, null when it cannot be cancelled); and
 *   {@code itineraries} ({@code id}, {@code cancellable}). Unpaid, expired and cancelled bookings are not listed.</li>
 *   <li>{@code charges}: {@code entries}, the tourist's payments that went through and every recorded refund,
 *   newest first ({@code type} PAYMENT or REFUND, {@code at}, {@code amount}, {@code itineraryId},
 *   {@code tripTitles}), and {@code totalPaid}, {@code totalRefunded} and {@code totalSpent} (paid minus
 *   refunded).</li>
 * </ul>
 * Saved data is deleted by {@link #deleteDashboardData()} and {@link ua.tqs.joyride.bdd.CommonSteps#tearDown()}.
 */
public class DashboardSteps {

    private static final String DASHBOARD = "/api/v1/dashboard";
    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String ITINERARIES = "/api/v1/itineraries";

    private static final BigDecimal PRICE = new BigDecimal("20.00");
    private static final int SEATS_LEFT = 10;

    /** Single trips leave in a few days, well over BR16's 24 hours, unless the step says otherwise. */
    private static final Duration TRIP_STARTS_IN = Duration.ofDays(3);

    /** BR15: time a tourist has to pay a booking. */
    private static final Duration TIME_TO_PAY = Duration.ofMinutes(15);

    /** The itinerary's trips: one hour long, 30 minutes apart (BR13), from two days ahead unless the step says. */
    private static final Duration ITINERARY_STARTS_IN = Duration.ofDays(2);
    private static final Duration TRIP_LENGTH = Duration.ofHours(1);
    private static final Duration GAP_BETWEEN_TRIPS = Duration.ofMinutes(30);
    private static final List<String> ITINERARY_COMPANIES = List.of("Ria Tours", "Tuk Aveiro", "Costa Nova Go");

    private final TripSearchSteps tripSearch;
    private final MutableClock clock;
    private final JdbcTemplate jdbc;

    /** The booking the scenario talks about ("it"). */
    private String bookingId;
    private String itineraryId;
    private final List<String> itineraryBookingIds = new ArrayList<>();
    private Response dashboard;

    public DashboardSteps(TripSearchSteps tripSearch, MutableClock clock, JdbcTemplate jdbc) {
        this.tripSearch = tripSearch;
        this.clock = clock;
        this.jdbc = jdbc;
    }

    /** Refunds and payments point to bookings, and bookings to itineraries: before CommonSteps' clean-up. */
    @After(value = "@SCRUM-68", order = 20000)
    public void deleteDashboardData() {
        jdbc.update("delete from refund");
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
        jdbc.update("delete from booking");
        jdbc.update("delete from itinerary_trip");
        jdbc.update("delete from itinerary");
    }

    /** The bookings of AC1 that the tourist will not take, as the feature names them. */
    @ParameterType("a booking waiting for payment|an expired booking|a paid booking I cancelled"
            + "|a booking the operator cancelled")
    public String hiddenBooking(String text) {
        return text;
    }

    // ----- Given -----

    @Given("I have a paid {word} booking")
    public void iHaveAPaidBooking(String state) {
        bookingId = paidBooking(clock.instant().plus(TRIP_STARTS_IN), PRICE);
        switch (state) {
            case "CONFIRMED" -> { /* paid and not taken yet: as it is */ }
            case "COMPLETED" -> setStatus(bookingId, "COMPLETED");
            default -> throw new IllegalArgumentException("Not a state of a paid booking: " + state);
        }
    }

    @Given("I have {hiddenBooking}")
    public void iHave(String booking) {
        switch (booking) {
            case "a booking waiting for payment" -> bookingId = unpaidBooking(PRICE);
            case "an expired booking" -> {
                bookingId = unpaidBooking(PRICE);
                clock.setInstant(clock.instant().plus(TIME_TO_PAY).plusSeconds(1));
            }
            case "a paid booking I cancelled" -> {
                bookingId = paidBooking(clock.instant().plus(TRIP_STARTS_IN), PRICE);
                assertStatus(cancelBooking(bookingId), 200);
            }
            // The operator's cancellation (SCRUM-55) is covered by its own feature; here only the outcome matters.
            case "a booking the operator cancelled" -> {
                bookingId = paidBooking(clock.instant().plus(TRIP_STARTS_IN), PRICE);
                setStatus(bookingId, "CANCELLED");
            }
            default -> throw new IllegalArgumentException("Unknown booking: " + booking);
        }
    }

    @Given("I paid {bigdecimal}€ by card for a booking")
    public void iPaidByCardForABooking(BigDecimal amount) {
        bookingId = paidBooking(clock.instant().plus(TRIP_STARTS_IN), amount);
    }

    @Given("I paid {bigdecimal}€ for an itinerary of {int} trips")
    public void iPaidForAnItineraryOfTrips(BigDecimal total, int trips) {
        paidItinerary(total, trips, ITINERARY_STARTS_IN);
    }

    @Given("I paid {bigdecimal}€ for an itinerary of {int} trips departing in {int} hours")
    public void iPaidForAnItineraryOfTripsDepartingIn(BigDecimal total, int trips, int hours) {
        paidItinerary(total, trips, Duration.ofHours(hours));
    }

    /** The tourist started paying a booking and Stripe declined the card: the booking stays unpaid. */
    @Given("a payment of mine failed")
    public void aPaymentOfMineFailed() {
        String booking = unpaidBooking(PRICE);
        Response payment = startPayment(BOOKINGS + "/" + booking + "/payments");
        assertWebhookAccepted(StripeWebhooks.PAYMENT_FAILED, payment);
    }

    /** The tourist started paying a booking and Stripe has not answered yet. */
    @Given("a payment of mine is still waiting for Stripe")
    public void aPaymentOfMineIsStillWaitingForStripe() {
        startPayment(BOOKINGS + "/" + unpaidBooking(PRICE) + "/payments");
    }

    /** Other tourists have paid bookings, so the empty dashboard also shows nothing of theirs. */
    @Given("I have no bookings")
    public void iHaveNoBookings() {
        tripSearch.scheduledTrip(VehicleCategory.MOLICEIRO, clock.instant().plus(TRIP_STARTS_IN), PRICE, SEATS_LEFT);
    }

    @Given("I paid {bigdecimal}€ for a booking of a trip that departs in {notice}")
    public void iPaidForABookingOfATripThatDepartsIn(BigDecimal amount, Duration notice) {
        bookingId = paidBooking(clock.instant().plus(notice), amount);
    }

    /** The trip left after the booking cutoff (BR12), so it was booked and paid, then the clock moves past its start. */
    @Given("I paid for a booking of a trip that started {int} minutes ago")
    public void iPaidForABookingOfATripThatStartedMinutesAgo(int minutes) {
        Instant start = clock.instant().plus(Duration.ofHours(1));
        bookingId = paidBooking(start, PRICE);
        clock.setInstant(start.plus(Duration.ofMinutes(minutes)));
    }

    /** What the web UI shows in the confirmation dialog before the tourist cancels. */
    @Given("the dashboard shows it can be cancelled with a {int}% refund")
    public void theDashboardShowsItCanBeCancelledWithARefund(int percent) {
        Map<String, Object> booking = listedBooking("active", bookingId);
        assertThat(booking.get("cancellable")).as("cancellable").isEqualTo(true);
        assertThat(booking.get("refundPercentNow")).as("refund if cancelled now").isEqualTo(percent);
    }

    // ----- When -----

    @When("I open the dashboard")
    public void iOpenTheDashboard() {
        dashboard = given().when().get(DASHBOARD);
    }

    /** The dashboard's "Cancel" calls the cancellation of SCRUM-61; the dashboard is then opened again. */
    @When("I cancel it from the dashboard")
    public void iCancelItFromTheDashboard() {
        assertStatus(cancelBooking(bookingId), 200);
        iOpenTheDashboard();
    }

    @When("I cancel the itinerary from the dashboard")
    public void iCancelTheItineraryFromTheDashboard() {
        iOpenTheDashboard();
        Map<String, Object> itinerary = listed("bookings.itineraries").stream()
                .filter(listed -> itineraryId.equals(listed.get("id")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("The itinerary is not on " + dashboard.asString()));
        assertThat(itinerary.get("cancellable")).as("itinerary cancellable").isEqualTo(true);

        assertStatus(given().when().post(ITINERARIES + "/" + itineraryId + "/cancellation"), 200);
        iOpenTheDashboard();
    }

    // ----- Then -----

    @Then("it appears under {string}")
    public void itAppearsUnder(String section) {
        listedBooking(section, bookingId);
        assertThat(ids(other(section))).as("not under %s too", other(section)).doesNotContain(bookingId);
    }

    @Then("it appears under {string} and cannot be cancelled")
    public void itAppearsUnderAndCannotBeCancelled(String section) {
        Map<String, Object> booking = listedBooking(section, bookingId);
        assertThat(booking.get("cancellable")).as("cancellable").isEqualTo(false);
        assertThat(booking.get("refundPercentNow")).as("refund if cancelled now").isNull();
    }

    @Then("it does not appear among my bookings")
    public void itDoesNotAppearAmongMyBookings() {
        assertNotListed(bookingId);
    }

    @Then("it no longer appears among my bookings")
    public void itNoLongerAppearsAmongMyBookings() {
        assertNotListed(bookingId);
    }

    @Then("none of its trips appears among my bookings")
    public void noneOfItsTripsAppearsAmongMyBookings() {
        assertThat(itineraryBookingIds).isNotEmpty();
        itineraryBookingIds.forEach(this::assertNotListed);
    }

    @Then("the booking shows {bigdecimal}€, {word} and {word}")
    public void theBookingShows(BigDecimal amount, String method, String status) {
        @SuppressWarnings("unchecked")
        Map<String, Object> payment = (Map<String, Object>) listedBooking("active", bookingId).get("payment");
        assertThat(payment).as("payment").isNotNull();
        assertThat(decimal(payment.get("amount"))).as("amount").isEqualByComparingTo(amount);
        assertThat(payment.get("method")).as("method").isEqualTo(method);
        assertThat(payment.get("status")).as("status").isEqualTo(status);
    }

    /** BR25: the itinerary was paid in one step, so one payment of the whole amount, for all its trips. */
    @Then("my payments and charges list one payment of {bigdecimal}€ for the itinerary")
    public void myPaymentsAndChargesListOnePaymentForTheItinerary(BigDecimal amount) {
        List<Map<String, Object>> entries = entries();
        assertThat(entries).as("payments and charges").hasSize(1);
        Map<String, Object> payment = entries.getFirst();
        assertThat(payment.get("type")).isEqualTo("PAYMENT");
        assertThat(decimal(payment.get("amount"))).as("amount").isEqualByComparingTo(amount);
        assertThat(payment.get("itineraryId")).as("itinerary").isEqualTo(itineraryId);
        assertThat((List<?>) payment.get("tripTitles")).as("trips paid").hasSameSizeAs(itineraryBookingIds);
    }

    @Then("neither appears in my payments and charges")
    public void neitherAppearsInMyPaymentsAndCharges() {
        iSeeNoPaymentsAndCharges();
    }

    @Then("I see no active and no past bookings")
    public void iSeeNoActiveAndNoPastBookings() {
        assertThat(listed("bookings.active")).as("active").isEmpty();
        assertThat(listed("bookings.past")).as("past").isEmpty();
    }

    @Then("I see no payments and charges")
    public void iSeeNoPaymentsAndCharges() {
        assertThat(entries()).as("payments and charges").isEmpty();
    }

    @Then("my payments and charges show a refund of {bigdecimal}€")
    public void myPaymentsAndChargesShowARefundOf(BigDecimal amount) {
        List<Map<String, Object>> refunds = refunds();
        assertThat(refunds).as("refunds").hasSize(1);
        assertThat(decimal(refunds.getFirst().get("amount"))).as("refund").isEqualByComparingTo(amount);
        assertThat(entries().getFirst().get("type")).as("newest entry").isEqualTo("REFUND");
    }

    /** BR16: nothing back, so no refund is recorded (SCRUM-61); the payment stays listed. */
    @Then("my payments and charges show no refund")
    public void myPaymentsAndChargesShowNoRefund() {
        assertThat(refunds()).as("refunds").isEmpty();
        assertThat(entries()).as("the payment is still listed").hasSize(1);
    }

    @Then("my payments and charges show {int} refunds of {bigdecimal}€")
    public void myPaymentsAndChargesShowRefundsOf(int count, BigDecimal amount) {
        List<Map<String, Object>> refunds = refunds();
        assertThat(refunds).as("refunds").hasSize(count);
        assertThat(refunds).allSatisfy(refund ->
                assertThat(decimal(refund.get("amount"))).as("refund").isEqualByComparingTo(amount));
    }

    /** Paid minus refunded; also checks that the request did not fail (AC3: an empty state, not an error). */
    @Then("my total spent is {bigdecimal}€")
    public void myTotalSpentIs(BigDecimal total) {
        assertThat(decimal(dashboard().path("charges.totalSpent"))).as("total spent").isEqualByComparingTo(total);
    }

    // ----- Helpers -----

    /** One seat on a new trip leaving at {@code start}, at this price, booked and paid: CONFIRMED. */
    private String paidBooking(Instant start, BigDecimal price) {
        String id = book(tripSearch.scheduledTrip(VehicleCategory.MOLICEIRO, start, price, SEATS_LEFT));
        pay(BOOKINGS + "/" + id + "/payments");
        return id;
    }

    /** One seat on a new trip, booked and not paid: PENDING_PAYMENT, for 15 minutes (BR15). */
    private String unpaidBooking(BigDecimal price) {
        return book(tripSearch.scheduledTrip(VehicleCategory.MOLICEIRO, clock.instant().plus(TRIP_STARTS_IN), price,
                SEATS_LEFT));
    }

    private static String book(Trip trip) {
        Response booking = given().contentType(ContentType.JSON)
                .body(Map.of("tripId", trip.getId().toString(), "seats", 1))
                .when().post(BOOKINGS);
        assertStatus(booking, 201);
        return booking.path("id");
    }

    /**
     * One person; the trips cost the same, together {@code total}, one per company, one after another (BR13) from
     * {@code startsIn}. Booked, then paid in one step (BR25).
     */
    private void paidItinerary(BigDecimal total, int trips, Duration startsIn) {
        BigDecimal price = total.divide(BigDecimal.valueOf(trips));
        assertStatus(given().contentType(ContentType.JSON).body(Map.of("seats", 1)).when().post(ITINERARIES), 201);
        Instant start = clock.instant().plus(startsIn);
        for (int i = 0; i < trips; i++) {
            Trip trip = tripSearch.scheduledTrip("Itinerary trip " + (i + 1),
                    ITINERARY_COMPANIES.get(i % ITINERARY_COMPANIES.size()), VehicleCategory.MOLICEIRO, start,
                    start.plus(TRIP_LENGTH), price, SEATS_LEFT);
            assertStatus(given().contentType(ContentType.JSON)
                    .body(Map.of("tripId", trip.getId().toString()))
                    .when().post(ITINERARIES + "/draft/trips"), 200);
            start = start.plus(TRIP_LENGTH).plus(GAP_BETWEEN_TRIPS);
        }

        Response booked = given().when().post(ITINERARIES + "/draft/bookings");
        assertStatus(booked, 201);
        itineraryId = booked.path("id");
        itineraryBookingIds.addAll(jdbc.queryForList("select id from booking where itinerary_id = ?", UUID.class,
                UUID.fromString(itineraryId)).stream().map(UUID::toString).toList());
        assertThat(itineraryBookingIds).hasSize(trips);

        BigDecimal charged = pay(ITINERARIES + "/" + itineraryId + "/payments");
        assertThat(charged).as("amount charged").isEqualByComparingTo(total);
    }

    /** Starts the payment by card and plays Stripe accepting it; returns the amount charged. */
    private static BigDecimal pay(String path) {
        Response payment = startPayment(path);
        assertWebhookAccepted(StripeWebhooks.PAYMENT_SUCCEEDED, payment);
        return decimal(payment.path("amount"));
    }

    private static Response startPayment(String path) {
        Response payment = given().contentType(ContentType.JSON).body(Map.of("method", "CARD")).when().post(path);
        assertStatus(payment, 201);
        return payment;
    }

    /** Stripe's event about the payment, signed as Stripe does; it must be acknowledged. */
    private static void assertWebhookAccepted(String type, Response payment) {
        String event = StripeWebhooks.paymentIntentEvent(type, payment.path("id"),
                decimal(payment.path("amount")).movePointRight(2).longValueExact());
        Response webhook = PaymentSteps.sendWebhook(event);
        assertThat(webhook.statusCode()).as(webhook.asString()).isBetween(200, 299);
    }

    private static Response cancelBooking(String id) {
        return given().when().post(BOOKINGS + "/" + id + "/cancellation");
    }

    /** For states the tourist cannot reach through the API (the operator ends or cancels the trip). */
    private void setStatus(String id, String status) {
        jdbc.update("""
                update booking set status_id = (select id from booking_status where status = ?)
                where id = ?
                """, status, UUID.fromString(id));
    }

    /** The dashboard last opened, or opened now when the scenario has not; it must not be an error (AC3). */
    private Response dashboard() {
        if (dashboard == null) {
            iOpenTheDashboard();
        }
        assertStatus(dashboard, 200);
        return dashboard;
    }

    private List<Map<String, Object>> listed(String path) {
        List<Map<String, Object>> list = dashboard().jsonPath().getList(path);
        assertThat(list).as("%s in %s", path, dashboard.asString()).isNotNull();
        return list;
    }

    private Map<String, Object> listedBooking(String section, String id) {
        return listed(sectionPath(section)).stream()
                .filter(booking -> id.equals(booking.get("id")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Booking " + id + " is not under " + section + " in "
                        + dashboard.asString()));
    }

    private void assertNotListed(String id) {
        assertThat(ids("active")).as("active").doesNotContain(id);
        assertThat(ids("past")).as("past").doesNotContain(id);
    }

    private List<Object> ids(String section) {
        return listed(sectionPath(section)).stream().map(booking -> booking.get("id")).toList();
    }

    private static String sectionPath(String section) {
        return switch (section) {
            case "active", "past" -> "bookings." + section;
            default -> throw new IllegalArgumentException("Not a section of the dashboard: " + section);
        };
    }

    private static String other(String section) {
        return "active".equals(section) ? "past" : "active";
    }

    private List<Map<String, Object>> entries() {
        return listed("charges.entries");
    }

    private List<Map<String, Object>> refunds() {
        return entries().stream().filter(entry -> "REFUND".equals(entry.get("type"))).toList();
    }

    private static BigDecimal decimal(Object value) {
        return new BigDecimal(String.valueOf(value));
    }

    private static void assertStatus(Response response, int status) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(status);
    }
}
