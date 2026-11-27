package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.service.payment.PaymentService;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.ApiTestConfiguration;
import ua.tqs.joyride.support.RecordingPaymentGateway;

/**
 * REST API of cancellations (SCRUM-61): {@code POST /api/v1/bookings/{id}/cancellation} and
 * {@code POST /api/v1/itineraries/{id}/cancellation}. Refund rules are unit-tested in {@code CancellationServiceTest}
 * and {@code RefundPolicyTest}; real commits, retries and concurrency live in {@link CancellationTransactionsIT}.
 */
@ApiIntegrationTest
@Transactional
class CancellationControllerIT {

    private static final Instant NOW = ApiTestConfiguration.NOW;
    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String ITINERARIES = "/api/v1/itineraries";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final String CARD = "{\"method\": \"CARD\"}";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private RecordingPaymentGateway gateway;

    @Autowired
    private PaymentService payments;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager em;

    private Jwt me;
    private Trip inThreeDays;

    @BeforeEach
    void setUp() {
        me = fixtures.tourist();
        inThreeDays = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(3)), 10);
    }

    @Test
    void cancelsUnpaidAndPaidBookingsRecordingRefundBeforeCommitOnly() throws Exception {
        // Unpaid booking -> 0 refund
        String unpaid = book(me, inThreeDays, 2);
        cancel(me, BOOKINGS + "/" + unpaid)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.bookings[0].status").value("CANCELLED"))
            .andExpect(jsonPath("$.totalRefund").value(0.0));

        // Paid 3 days ahead -> 100% refund recorded PENDING, payment REFUNDED, gateway untouched before commit
        String fullId = book(me, inThreeDays, 2);
        String fullPayment = payAndConfirm(BOOKINGS + "/" + fullId);
        cancel(me, BOOKINGS + "/" + fullId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.bookings[0].refundPercent").value(100))
            .andExpect(jsonPath("$.totalRefund").value(30.00));
        assertThat(refunded(fullId)).isEqualByComparingTo("30.00");
        assertThat(paymentStatus(fullPayment)).isEqualTo("REFUNDED");

        // Paid 10 hours ahead -> 50% refund, payment stays SUCCEEDED
        Trip inTenHours = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(10)), 10);
        String halfId = book(me, inTenHours, 1);
        String halfPayment = payAndConfirm(BOOKINGS + "/" + halfId);
        cancel(me, BOOKINGS + "/" + halfId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.bookings[0].refundPercent").value(50))
            .andExpect(jsonPath("$.totalRefund").value(7.50));
        assertThat(paymentStatus(halfPayment)).isEqualTo("SUCCEEDED");
        assertThat(gateway.allRefunds()).isEmpty();
    }

    @Test
    void cancelsSingleTripOrWholeItineraryAndAllowsPayingRemainderInCart() throws Exception {
        // Cancel one trip of a paid itinerary: other stays CONFIRMED, itinerary stays BOOKED
        String partialId = bookItinerary(me, inThreeDays, laterThat(inThreeDays));
        payAndConfirm(ITINERARIES + "/" + partialId);
        List<String> trips = bookingsOf(partialId);
        cancel(me, BOOKINGS + "/" + trips.getFirst())
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.bookings[0].refundAmount").value(15.00));
        assertThat(stateOf(trips.get(1))).isEqualTo("CONFIRMED");
        assertThat(itineraryStatus(partialId)).isEqualTo("BOOKED");

        // Cancel whole paid itinerary
        String wholeId = bookItinerary(me, inThreeDays, laterThat(inThreeDays));
        String wholePayment = payAndConfirm(ITINERARIES + "/" + wholeId);
        cancel(me, ITINERARIES + "/" + wholeId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.bookings[*].status").value(everyItem(is("CANCELLED"))))
            .andExpect(jsonPath("$.totalRefund").value(30.00));
        assertThat(itineraryStatus(wholeId)).isEqualTo("CANCELLED");
        assertThat(paymentStatus(wholePayment)).isEqualTo("REFUNDED");

        // Cancel one unpaid trip in cart and pay the rest
        String cartItinerary = bookItinerary(me, inThreeDays, laterThat(inThreeDays));
        cancel(me, BOOKINGS + "/" + bookingsOf(cartItinerary).getFirst()).andExpect(status().isOk());
        pay(ITINERARIES + "/" + cartItinerary)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.amount").value(15.00));
    }

    @Test
    void refusesAlreadyCancelledBookingAndEnforcesOwnershipAndRole() throws Exception {
        String bookingId = book(me, inThreeDays, 2);
        cancel(me, BOOKINGS + "/" + bookingId).andExpect(status().isOk());
        cancel(me, BOOKINGS + "/" + bookingId)
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail", containsString("CANCELLED")));

        Jwt other = fixtures.tourist();
        String theirBooking = book(other, inThreeDays, 1);
        String theirItinerary = bookItinerary(other, laterThat(inThreeDays));
        cancel(me, BOOKINGS + "/" + theirBooking).andExpect(status().isNotFound());
        cancel(me, ITINERARIES + "/" + theirItinerary).andExpect(status().isNotFound());

        mvc.perform(post(BOOKINGS + "/" + theirBooking + "/cancellation")).andExpect(status().isUnauthorized());
        cancel(fixtures.tokenFor(UUID.randomUUID().toString(), "OPERATOR"), BOOKINGS + "/" + theirBooking)
            .andExpect(status().isForbidden());
    }

    private ResultActions cancel(Jwt user, String resource) throws Exception {
        return mvc.perform(fixtures.as(user, post(resource + "/cancellation")));
    }

    private ResultActions pay(String resource) throws Exception {
        return mvc.perform(fixtures.as(me, post(resource + "/payments")
            .contentType(MediaType.APPLICATION_JSON).content(CARD)));
    }

    private String payAndConfirm(String resource) throws Exception {
        String body = pay(resource).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String paymentId = JsonPath.read(body, "$.id");
        payments.paymentConfirmed(UUID.fromString(paymentId));
        return paymentId;
    }

    private String book(Jwt tourist, Trip trip, int seats) throws Exception {
        String body = mvc.perform(fixtures.as(tourist, post(BOOKINGS).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\": \"" + trip.getId() + "\", \"seats\": " + seats + "}")))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private Trip laterThat(Trip trip) {
        return fixtures.trip(VehicleCategory.MOLICEIRO, trip.getScheduledStart().plus(Duration.ofHours(2)), 10);
    }

    private String bookItinerary(Jwt tourist, Trip... trips) throws Exception {
        mvc.perform(fixtures.as(tourist, post(ITINERARIES).contentType(MediaType.APPLICATION_JSON)
                .content("{\"seats\": 1}")))
            .andExpect(status().isCreated());
        for (Trip added : trips) {
            mvc.perform(fixtures.as(tourist, post(ITINERARIES + "/draft/trips").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"tripId\": \"" + added.getId() + "\"}")))
                .andExpect(status().isOk());
        }
        String body = mvc.perform(fixtures.as(tourist, post(ITINERARIES + "/draft/bookings")))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private List<String> bookingsOf(String itineraryId) {
        em.flush();
        return jdbc.queryForList("""
                select b.id from booking b join trip t on t.id = b.trip_id
                where b.itinerary_id = ? order by t.scheduled_start
                """, UUID.class, UUID.fromString(itineraryId)).stream().map(UUID::toString).toList();
    }

    private String stateOf(String bookingId) {
        em.flush();
        return jdbc.queryForObject("""
                select s.status from booking b join booking_status s on s.id = b.status_id where b.id = ?
                """, String.class, UUID.fromString(bookingId));
    }

    private BigDecimal refunded(String bookingId) {
        em.flush();
        return jdbc.queryForObject("select coalesce(sum(amount), 0) from refund where booking_id = ?",
            BigDecimal.class, UUID.fromString(bookingId));
    }

    private String paymentStatus(String paymentId) {
        em.flush();
        return jdbc.queryForObject("select status from payment where id = ?", String.class,
            UUID.fromString(paymentId));
    }

    private String itineraryStatus(String itineraryId) {
        em.flush();
        return jdbc.queryForObject("select status from itinerary where id = ?", String.class,
            UUID.fromString(itineraryId));
    }
}
