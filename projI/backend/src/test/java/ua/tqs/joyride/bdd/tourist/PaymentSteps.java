package ua.tqs.joyride.bdd.tourist;

import static io.restassured.RestAssured.given;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ua.tqs.joyride.bdd.CommonSteps;
import ua.tqs.joyride.bdd.CucumberSpringConfiguration;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.support.MutableClock;

/**
 * Steps of tourist/pay_booking_online.feature (SCRUM-62). They drive the REST API, like the web UI will, and play
 * Stripe (test mode) by posting signed webhooks, so the signature check, the controller, the service and the
 * database all run. The payment gateway is the {@code FakePaymentGatewayAdapter}: no request leaves the test.
 * <ul>
 *   <li>{@code POST /api/v1/bookings/{id}/payments} with {@code {"method": "CARD"}} starts the online payment of the
 *   tourist's own {@code PENDING_PAYMENT} booking: 201 with the payment ({@code id}, {@code amount}); 422 with the
 *   reason in {@code detail} when the booking is not waiting for payment, e.g. EXPIRED (BR15).</li>
 *   <li>{@code POST /api/v1/itineraries/{id}/payments} does the same for every booking of a booked itinerary, in one
 *   payment (BR25).</li>
 *   <li>{@code POST /api/v1/payments/webhook} receives Stripe's events. It needs no access token: the
 *   {@code Stripe-Signature} header, made with the webhook secret, is what proves Stripe sent it. The PaymentIntent
 *   carries our payment's id in {@code metadata.paymentId}. {@code payment_intent.succeeded} confirms the bookings
 *   of the payment (BR24) and records how the amount is allocated to each company ({@code payment_alloc});
 *   {@code payment_intent.payment_failed} leaves them {@code PENDING_PAYMENT}. An event already received has no
 *   further effect; every valid event gets a 2xx.</li>
 * </ul>
 * A confirmed booking gets its {@code code}. Payments and their allocations are read from the database, as the
 * tourist does not see them. Saved data is deleted by {@link #deletePayments()} and {@link CommonSteps#tearDown()}.
 */
public class PaymentSteps {

    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String ITINERARIES = "/api/v1/itineraries";
    private static final String WEBHOOK = "/api/v1/payments/webhook";

    /** BR15: time a tourist has to pay a booking. */
    private static final Duration TIME_TO_PAY = Duration.ofMinutes(15);

    /** Trips of these scenarios leave well after the booking cutoff (BR12). */
    private static final Duration TRIP_STARTS_IN = Duration.ofHours(2);
    private static final BigDecimal PRICE = new BigDecimal("10.00");
    private static final int SEATS = 2;
    private static final int SEATS_LEFT = 10;

    /** The trips of the itinerary: one hour long, 30 minutes apart (BR13), starting tomorrow. */
    private static final Duration ITINERARY_STARTS_IN = Duration.ofDays(1);
    private static final Duration TRIP_LENGTH = Duration.ofHours(1);
    private static final Duration GAP_BETWEEN_TRIPS = Duration.ofMinutes(30);

    private final CommonSteps common;
    private final TripSearchSteps tripSearch;
    private final MutableClock clock;
    private final JdbcTemplate jdbc;

    private String bookingId;
    private BigDecimal bookingPrice;
    private Instant bookedAt;
    private String itineraryId;
    private String paymentId;
    private BigDecimal paymentAmount;
    private int paymentRequests;
    private final List<Response> webhookResponses = new ArrayList<>();
    private String codeAfterFirstWebhook;

    public PaymentSteps(CommonSteps common, TripSearchSteps tripSearch, MutableClock clock, JdbcTemplate jdbc) {
        this.common = common;
        this.tripSearch = tripSearch;
        this.clock = clock;
        this.jdbc = jdbc;
    }

    /** Payments point to bookings and tourists, and bookings to itineraries: they go before CommonSteps' clean-up. */
    @After(value = "@SCRUM-62", order = 20000)
    public void deletePayments() {
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
        jdbc.update("delete from booking");
        jdbc.update("delete from itinerary_trip");
        jdbc.update("delete from itinerary");
    }

    // ----- Given -----

    @Given("a PENDING_PAYMENT booking")
    public void aPendingPaymentBooking() {
        Trip trip = tripSearch.scheduledTrip(VehicleCategory.MOLICEIRO, clock.instant().plus(TRIP_STARTS_IN), PRICE,
                SEATS_LEFT);
        bookedAt = clock.instant();
        Response booking = given().contentType(ContentType.JSON)
                .body(Map.of("tripId", trip.getId().toString(), "seats", SEATS))
                .when().post(BOOKINGS);
        assertStatus(booking, 201);
        assertThat(booking.<String>path("status")).isEqualTo("PENDING_PAYMENT");
        bookingId = booking.path("id");
        bookingPrice = new BigDecimal(booking.path("price").toString());
    }

    /** BR15: one second after the 15 minutes to pay; opening the booking stores it as EXPIRED. */
    @Given("the booking is EXPIRED")
    public void theBookingIsExpired() {
        aPendingPaymentBooking();
        clock.setInstant(bookedAt.plus(TIME_TO_PAY).plusSeconds(1));
        assertThat(myBooking(bookingId).<String>path("status")).isEqualTo("EXPIRED");
    }

    @Given("I started paying it")
    public void iStartedPayingIt() {
        payTheBooking();
    }

    /**
     * BR15: one second after the 15 minutes to pay. The booking is not opened, so it is still stored as
     * PENDING_PAYMENT, as before the expiry job runs: the webhook must check the time itself.
     */
    @Given("the hold expired")
    public void theHoldExpired() {
        clock.setInstant(bookedAt.plus(TIME_TO_PAY).plusSeconds(1));
    }

    /** The trips, one person each, in the order of the table; the itinerary is booked, not paid yet. */
    @Given("an itinerary of {bigdecimal}€ with trips from {int} companies:")
    public void anItineraryWithTripsFromCompanies(BigDecimal total, int companies, List<Map<String, String>> rows) {
        assertThat(rows.stream().map(row -> new BigDecimal(row.get("price"))).reduce(BigDecimal.ZERO,
                BigDecimal::add)).as("prices of the trips").isEqualByComparingTo(total);
        assertThat(rows.stream().map(row -> row.get("company")).distinct()).as("companies").hasSize(companies);

        assertStatus(given().contentType(ContentType.JSON).body(Map.of("seats", 1)).when().post(ITINERARIES), 201);
        Instant start = clock.instant().plus(ITINERARY_STARTS_IN);
        for (Map<String, String> row : rows) {
            Trip trip = tripSearch.scheduledTrip(row.get("title"), row.get("company"), VehicleCategory.MOLICEIRO,
                    start, start.plus(TRIP_LENGTH), new BigDecimal(row.get("price")), SEATS_LEFT);
            assertStatus(given().contentType(ContentType.JSON)
                    .body(Map.of("tripId", trip.getId().toString()))
                    .when().post(ITINERARIES + "/draft/trips"), 200);
            start = start.plus(TRIP_LENGTH).plus(GAP_BETWEEN_TRIPS);
        }

        Response itinerary = given().when().post(ITINERARIES + "/draft/bookings");
        assertStatus(itinerary, 201);
        assertThat(new BigDecimal(itinerary.path("totalPrice").toString())).isEqualByComparingTo(total);
        itineraryId = itinerary.path("id");
    }

    // ----- When -----

    /** The tourist pays the booking online and Stripe accepts the card. */
    @When("Stripe \\(test mode) reports a successful payment")
    public void stripeReportsASuccessfulPayment() {
        if (paymentId == null) {
            payTheBooking();
        }
        webhookResponses.add(sendWebhook(event("payment_intent.succeeded", "succeeded")));
        assertStatus2xx(webhookResponses.getLast());
    }

    /** The tourist pays the booking online and Stripe declines the card. */
    @When("the payment fails")
    public void thePaymentFails() {
        payTheBooking();
        Response response = sendWebhook(event("payment_intent.payment_failed", "requires_payment_method"));
        assertStatus2xx(response);
    }

    /** Stripe retries an event it already delivered: the same event, with the same id, arrives twice. */
    @When("Stripe send(s) the same webhook twice")
    public void stripeSendsTheSameWebhookTwice() {
        payTheBooking();
        String event = event("payment_intent.succeeded", "succeeded");
        webhookResponses.add(sendWebhook(event));
        codeAfterFirstWebhook = bookingCode(bookingId);
        webhookResponses.add(sendWebhook(event));
    }

    @When("I try to pay")
    public void iTryToPay() {
        common.setResponse(startPayment(BOOKINGS + "/" + bookingId + "/payments"));
    }

    /** One request pays every booking of the itinerary (BR25). */
    @When("I pay the itinerary")
    public void iPayTheItinerary() {
        Response payment = startPayment(ITINERARIES + "/" + itineraryId + "/payments");
        assertStatus(payment, 201);
        paymentStarted(payment);
    }

    // ----- Then -----

    @Then("the booking becomes CONFIRMED")
    public void theBookingBecomesConfirmed() {
        assertThat(myBooking(bookingId).<String>path("status")).isEqualTo("CONFIRMED");
        assertThat(bookingCode(bookingId)).as("booking code").isNotBlank();
    }

    /** The time to pay does not restart; a second payment, one second before it ends, confirms the booking. */
    @Then("the booking stays PENDING_PAYMENT and I can try again before the hold expires")
    public void theBookingStaysPendingAndICanTryAgain() {
        Response booking = myBooking(bookingId);
        assertThat(booking.<String>path("status")).isEqualTo("PENDING_PAYMENT");
        assertThat(Instant.parse(booking.path("expiresAt"))).isEqualTo(bookedAt.plus(TIME_TO_PAY));
        assertThat(bookingCode(bookingId)).as("booking code").isNull();
        assertThat(allocatedAmount()).as("nothing is allocated to the company").isEqualByComparingTo("0");

        clock.setInstant(bookedAt.plus(TIME_TO_PAY).minusSeconds(1));
        payTheBooking();
        stripeReportsASuccessfulPayment();
        theBookingBecomesConfirmed();
    }

    @Then("the booking is confirmed once and nothing is charged twice")
    public void theBookingIsConfirmedOnce() {
        assertThat(webhookResponses).hasSize(2).allSatisfy(PaymentSteps::assertStatus2xx);
        theBookingBecomesConfirmed();
        assertThat(bookingCode(bookingId)).as("the code is not created again").isEqualTo(codeAfterFirstWebhook);
        assertThat(paymentCount()).as("payments").isEqualTo(1);
        assertThat(allocatedAmount()).as("amount allocated to the company").isEqualByComparingTo(bookingPrice);
    }

    @Then("payment is refused")
    public void paymentIsRefused() {
        Response response = common.response();
        assertStatus(response, 422);
        assertThat(response.<String>path("detail")).isNotBlank();
        assertThat(myBooking(bookingId).<String>path("status")).isEqualTo("EXPIRED");
        assertThat(paymentCount()).as("payments").isZero();
    }

    /**
     * The webhook is still answered with a 2xx (checked when it is sent), so Stripe does not keep retrying it; the
     * booking is not confirmed and nothing is allocated to the company.
     */
    @Then("the payment is rejected and the booking stays EXPIRED")
    public void thePaymentIsRejectedAndTheBookingStaysExpired() {
        assertThat(myBooking(bookingId).<String>path("status")).isEqualTo("EXPIRED");
        assertThat(bookingCode(bookingId)).as("booking code").isNull();
        assertThat(allocatedAmount()).as("nothing is allocated to the company").isEqualByComparingTo("0");
    }

    /**
     * Stripe took the money but the booking was not confirmed, so all of it goes back automatically: the payment is
     * stored as {@code REFUNDED} (column {@code payment.status}, V8), for its whole amount. That the refund is asked
     * of the gateway is checked by the unit tests of the Payments service (mocked {@code PaymentGatewayPort}) and the
     * adapter's integration tests.
     */
    @Then("the payment is refunded")
    public void thePaymentIsRefunded() {
        Map<String, Object> payment = jdbc.queryForMap("select status, amount from payment where id = ?",
                UUID.fromString(paymentId));
        assertThat(payment.get("status")).isEqualTo("REFUNDED");
        assertThat((BigDecimal) payment.get("amount")).as("amount refunded").isEqualByComparingTo(bookingPrice);
    }

    @Then("the payment is split by company:")
    public void thePaymentIsSplitByCompany(List<Map<String, String>> expected) {
        Map<String, BigDecimal> parts = jdbc.query("""
                select c.name, sum(a.amount) as amount from payment_alloc a
                join company c on c.id = a.company_id
                where a.payment_id = ?
                group by c.name
                """, rs -> {
                    Map<String, BigDecimal> byCompany = new HashMap<>();
                    while (rs.next()) {
                        byCompany.put(rs.getString("name"), rs.getBigDecimal("amount"));
                    }
                    return byCompany;
                }, UUID.fromString(paymentId));

        assertThat(parts).as("parts by company").hasSameSizeAs(expected);
        for (Map<String, String> row : expected) {
            assertThat(parts.get(row.get("company"))).as("part of %s", row.get("company"))
                    .isEqualByComparingTo(new BigDecimal(row.get("amount")));
        }
    }

    /** BR25: to the cent, both the parts of the companies and the amount charged. */
    @Then("the parts add up to exactly {bigdecimal}€")
    public void thePartsAddUpToExactly(BigDecimal total) {
        BigDecimal parts = jdbc.queryForObject("select sum(amount) from payment_alloc where payment_id = ?",
                BigDecimal.class, UUID.fromString(paymentId));
        assertThat(parts).isEqualByComparingTo(total);
        assertThat(paymentAmount).as("amount charged").isEqualByComparingTo(total);
    }

    /** One payment request and one payment confirm every booking of the itinerary. */
    @Then("the user only clicks one button to pay for everything")
    public void theUserOnlyClicksOneButtonToPayForEverything() {
        assertThat(paymentRequests).as("payment requests").isEqualTo(1);
        assertThat(paymentCount()).as("payments").isEqualTo(1);
        List<String> bookings = jdbc.queryForList("select id from booking where itinerary_id = ?", UUID.class,
                UUID.fromString(itineraryId)).stream().map(UUID::toString).toList();
        assertThat(bookings).isNotEmpty();
        assertThat(bookings).allSatisfy(id ->
                assertThat(myBooking(id).<String>path("status")).as("booking %s", id).isEqualTo("CONFIRMED"));
    }

    // ----- Helpers -----

    /** The tourist starts the online payment of the booking; it must be accepted. */
    private void payTheBooking() {
        Response payment = startPayment(BOOKINGS + "/" + bookingId + "/payments");
        assertStatus(payment, 201);
        paymentStarted(payment);
    }

    private Response startPayment(String path) {
        paymentRequests++;
        return given().contentType(ContentType.JSON).body(Map.of("method", "CARD")).when().post(path);
    }

    private void paymentStarted(Response payment) {
        paymentId = payment.path("id");
        paymentAmount = new BigDecimal(payment.path("amount").toString());
        assertThat(paymentId).as("payment id").isNotBlank();
    }

    /**
     * A Stripe event about the PaymentIntent of the current payment, with a new event id. Amounts are in cents, as
     * Stripe sends them.
     */
    private String event(String type, String intentStatus) {
        return """
                {
                  "id": "evt_test_%s",
                  "object": "event",
                  "type": "%s",
                  "livemode": false,
                  "created": %d,
                  "data": {
                    "object": {
                      "id": "pi_test_%s",
                      "object": "payment_intent",
                      "amount": %d,
                      "currency": "eur",
                      "status": "%s",
                      "metadata": {
                        "paymentId": "%s"
                      }
                    }
                  }
                }
                """.formatted(UUID.randomUUID().toString().replace("-", ""), type, Instant.now().getEpochSecond(),
                paymentId.replace("-", ""), paymentAmount.movePointRight(2).intValueExact(), intentStatus, paymentId);
    }

    /** Posts the event as Stripe does: signed, and without the tourist's access token. */
    private static Response sendWebhook(String event) {
        RequestSpecification loggedIn = RestAssured.requestSpecification;
        RestAssured.requestSpecification = null;
        try {
            return given().contentType(ContentType.JSON)
                    .header("Stripe-Signature", signature(event))
                    .body(event)
                    .when().post(WEBHOOK);
        } finally {
            RestAssured.requestSpecification = loggedIn;
        }
    }

    /**
     * Stripe's signature: {@code t=<timestamp>,v1=<HMAC-SHA256 of "<timestamp>.<payload>" with the webhook secret>}.
     * The timestamp is the real time, not the scenario's clock: the Stripe SDK refuses events signed more than five
     * minutes from the system time.
     */
    private static String signature(String payload) {
        long timestamp = Instant.now().getEpochSecond();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(CucumberSpringConfiguration.STRIPE_WEBHOOK_SECRET.getBytes(UTF_8),
                    "HmacSHA256"));
            byte[] signed = mac.doFinal((timestamp + "." + payload).getBytes(UTF_8));
            return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(signed);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Response myBooking(String id) {
        Response booking = given().when().get(BOOKINGS + "/" + id);
        assertStatus(booking, 200);
        return booking;
    }

    private String bookingCode(String id) {
        return jdbc.queryForObject("select code from booking where id = ?", String.class, UUID.fromString(id));
    }

    /** Payments saved in this scenario (the table is emptied after each one). */
    private int paymentCount() {
        Integer count = jdbc.queryForObject("select count(*) from payment", Integer.class);
        return count == null ? 0 : count;
    }

    private BigDecimal allocatedAmount() {
        return jdbc.queryForObject("select coalesce(sum(amount), 0) from payment_alloc", BigDecimal.class);
    }

    private static void assertStatus(Response response, int status) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(status);
    }

    private static void assertStatus2xx(Response response) {
        assertThat(response.statusCode()).as(response.asString()).isBetween(200, 299);
    }
}
