package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.exception.PaymentGatewayException;
import ua.tqs.joyride.service.payment.PaymentService;
import ua.tqs.joyride.service.payment.RefundSender;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.ApiTestConfiguration;
import ua.tqs.joyride.support.RecordingPaymentGateway;

/**
 * Cancellations (SCRUM-61) whose transactions really commit (no rollback, unlike {@link CancellationControllerIT}):
 * verifies {@code afterCommit} refund dispatch, retry on gateway failure, and concurrent cancellation races.
 */
@ApiIntegrationTest
class CancellationTransactionsIT {

    private static final int COPIES = 4;
    private static final Instant NOW = ApiTestConfiguration.NOW;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private RecordingPaymentGateway gateway;

    @Autowired
    private PaymentService payments;

    @Autowired
    private RefundSender refunds;

    @Autowired
    private JdbcTemplate jdbc;

    private Jwt me;
    private Trip trip;

    @BeforeEach
    void setUp() {
        me = fixtures.tourist();
        trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(3)), 10);
    }

    @AfterEach
    void deleteData() {
        jdbc.update("delete from refund");
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
        jdbc.update("delete from notification");
        fixtures.deleteCreated();
    }

    @Test
    void theRefundIsSentToStripeOnceTheCancellationIsCommitted() throws Exception {
        String bookingId = paidBooking();

        mvc.perform(cancellation(bookingId)).andExpect(status().isOk());

        assertThat(gateway.allRefunds()).singleElement().satisfies(call -> {
            assertThat(call.amount()).isEqualByComparingTo("30.00");
            assertThat(call.idempotencyKey()).isEqualTo("cancel-" + bookingId);
        });
        assertThat(refundStatus(bookingId)).isEqualTo("SUCCEEDED");
    }

    @Test
    void aRefundStripeDidNotTakeIsSentAgainWithTheSameAmountAndKey() throws Exception {
        String bookingId = paidBooking();
        gateway.failNextRefund(new PaymentGatewayException("Stripe is down", null));

        mvc.perform(cancellation(bookingId)).andExpect(status().isOk());
        assertThat(stateOf(bookingId)).isEqualTo("CANCELLED");
        assertThat(refundStatus(bookingId)).isEqualTo("PENDING");

        refunds.sendPendingRecordedBefore(NOW.plusSeconds(1));

        assertThat(gateway.allRefunds()).hasSize(2).allSatisfy(call -> {
            assertThat(call.amount()).isEqualByComparingTo("30.00");
            assertThat(call.idempotencyKey()).isEqualTo("cancel-" + bookingId);
        });
        assertThat(refundStatus(bookingId)).isEqualTo("SUCCEEDED");
    }

    @RepeatedTest(3)
    void theTouristAndTheOperatorCancellingAtOnceRefundOnce() throws Exception {
        String bookingId = paidBooking();
        Jwt operator = fixtures.operatorOf(trip.getCompany());

        List<Integer> statuses = atTheSameTime(2, List.<Callable<Integer>>of(
            () -> mvc.perform(cancellation(bookingId)).andReturn().getResponse().getStatus(),
            () -> mvc.perform(fixtures.as(operator, put("/api/v1/company/trips/" + trip.getId() + "/state")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"state\": \"CANCELLED\"}")))
                .andReturn().getResponse().getStatus()));

        assertThat(statuses.get(1)).as("operator").isEqualTo(200);
        assertThat(statuses.get(0)).as("tourist").isIn(200, 422);
        assertThat(stateOf(bookingId)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select count(*) from refund where booking_id = ?", Integer.class,
            UUID.fromString(bookingId))).isEqualTo(1);
        assertThat(gateway.allRefunds()).hasSize(1);
    }

    @RepeatedTest(3)
    void cancellingTheLastTwoTripsOfAnItineraryAtOnceCancelsIt() throws Exception {
        Trip later = fixtures.trip(VehicleCategory.MOLICEIRO, trip.getScheduledStart().plus(Duration.ofHours(2)), 10);
        String itineraryId = bookItinerary(trip, later);
        List<String> itsBookings = jdbc.queryForList("select id from booking where itinerary_id = ?", UUID.class,
            UUID.fromString(itineraryId)).stream().map(UUID::toString).toList();

        List<Integer> statuses = atTheSameTime(2, List.<Callable<Integer>>of(
            () -> mvc.perform(cancellation(itsBookings.get(0))).andReturn().getResponse().getStatus(),
            () -> mvc.perform(cancellation(itsBookings.get(1))).andReturn().getResponse().getStatus()));

        assertThat(statuses).containsOnly(200);
        assertThat(jdbc.queryForObject("select status from itinerary where id = ?", String.class,
            UUID.fromString(itineraryId))).isEqualTo("CANCELLED");
    }

    @Test
    void theSameCancellationAtTheSameTimeRefundsOnce() throws Exception {
        String bookingId = book();
        String paymentId = startPayment(bookingId);
        payments.paymentConfirmed(UUID.fromString(paymentId));

        List<Integer> statuses = atTheSameTime(COPIES, () -> mvc.perform(cancellation(bookingId))
            .andReturn().getResponse().getStatus());

        assertThat(statuses).containsOnlyOnce(200).containsOnly(200, 422);
        assertThat(stateOf(bookingId)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select count(*) from refund where booking_id = ?", Integer.class,
            UUID.fromString(bookingId))).isEqualTo(1);
        assertThat(gateway.allRefunds()).hasSize(1);
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");
    }

    @RepeatedTest(3)
    void cancellingWhileStripeReportsThePaymentRefundsItOnce() throws Exception {
        String bookingId = book();
        String paymentId = startPayment(bookingId);

        List<Object> results = atTheSameTime(2, List.<Callable<Object>>of(
            () -> mvc.perform(cancellation(bookingId)).andReturn().getResponse().getStatus(),
            () -> {
                payments.paymentConfirmed(UUID.fromString(paymentId));
                return "reported";
            }));

        assertThat(results).contains(200, "reported");
        assertThat(stateOf(bookingId)).isEqualTo("CANCELLED");
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");
        assertThat(gateway.allRefunds()).hasSize(1);
    }

    private String paidBooking() throws Exception {
        String bookingId = book();
        payments.paymentConfirmed(UUID.fromString(startPayment(bookingId)));
        return bookingId;
    }

    private String bookItinerary(Trip... trips) throws Exception {
        mvc.perform(fixtures.as(me, post("/api/v1/itineraries").contentType(MediaType.APPLICATION_JSON)
                .content("{\"seats\": 1}")))
            .andExpect(status().isCreated());
        for (Trip added : trips) {
            mvc.perform(fixtures.as(me, post("/api/v1/itineraries/draft/trips").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"tripId\": \"" + added.getId() + "\"}")))
                .andExpect(status().isOk());
        }
        String body = mvc.perform(fixtures.as(me, post("/api/v1/itineraries/draft/bookings")))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String refundStatus(String bookingId) {
        return jdbc.queryForObject("select status from refund where booking_id = ?", String.class,
            UUID.fromString(bookingId));
    }

    private String book() throws Exception {
        String body = mvc.perform(fixtures.as(me, post("/api/v1/bookings").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\": \"" + trip.getId() + "\", \"seats\": 2}")))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String startPayment(String bookingId) throws Exception {
        String body = mvc.perform(fixtures.as(me, post("/api/v1/bookings/" + bookingId + "/payments")
                .contentType(MediaType.APPLICATION_JSON).content("{\"method\": \"CARD\"}")))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private MockHttpServletRequestBuilder cancellation(String bookingId) {
        return fixtures.as(me, post("/api/v1/bookings/" + bookingId + "/cancellation"));
    }

    private static <T> List<T> atTheSameTime(int copies, Callable<T> task) throws Exception {
        List<Callable<T>> tasks = new ArrayList<>();
        for (int i = 0; i < copies; i++) {
            tasks.add(task);
        }
        return atTheSameTime(copies, tasks);
    }

    private static <T> List<T> atTheSameTime(int threads, List<Callable<T>> tasks) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<T>> pending = new ArrayList<>();
            for (Callable<T> task : tasks) {
                pending.add(executor.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> result : pending) {
                results.add(result.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }

    private String stateOf(String bookingId) {
        return jdbc.queryForObject("""
                select s.status from booking b join booking_status s on s.id = b.status_id where b.id = ?
                """, String.class, UUID.fromString(bookingId));
    }

    private String paymentStatus(String paymentId) {
        return jdbc.queryForObject("select status from payment where id = ?", String.class,
            UUID.fromString(paymentId));
    }
}
