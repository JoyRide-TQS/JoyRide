package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.ApiTestConfiguration;
import ua.tqs.joyride.support.MutableClock;
import ua.tqs.joyride.support.RecordingPaymentGateway;
import ua.tqs.joyride.support.StripeWebhooks;

/**
 * Online payments (SCRUM-62) whose transactions really commit (no rollback, unlike {@link PaymentControllerIT}):
 * concurrent duplicate webhooks confirm once (BR24), a refused payment keeps the booking EXPIRED (BR15), and a payment
 * confirmed around the start of its trip either keeps the booking or is refunded in full (SCRUM-446).
 */
@ApiIntegrationTest
class PaymentTransactionsIT {

    private static final String SECRET = ApiTestConfiguration.STRIPE_WEBHOOK_SECRET;
    private static final String WEBHOOK = "/api/v1/payments/webhook";
    private static final Instant NOW = ApiTestConfiguration.NOW;
    private static final int COPIES = 4;

    /** SCRUM-446: the trip starts 20 minutes after it is booked, within the 30 minutes its company gives to pay. */
    private static final Instant TRIP_START = NOW.plus(Duration.ofMinutes(20));

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private RecordingPaymentGateway gateway;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void deleteData() {
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
        jdbc.update("delete from company_rules");
        fixtures.deleteCreated();
    }

    /** BR24: the same webhook event arriving concurrently confirms the booking and creates one allocation only once. */
    @Test
    void theSameWebhookArrivingTogetherConfirmsTheBookingOnce() throws Exception {
        Jwt me = fixtures.tourist();
        Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(2)), 10);
        String bookingId = book(me, trip);
        String paymentId = pay(me, bookingId);
        String event = StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED, paymentId, 3000);

        List<MockHttpServletResponse> responses = sendAtTheSameTime(event);

        assertThat(responses).allSatisfy(response -> assertThat(response.getStatus()).isEqualTo(200));
        assertThat(jdbc.queryForObject("""
                select s.status from booking b join booking_status s on s.id = b.status_id where b.id = ?
                """, String.class, UUID.fromString(bookingId))).isEqualTo("CONFIRMED");
        assertThat(jdbc.queryForObject("select status from payment where id = ?", String.class,
            UUID.fromString(paymentId))).isEqualTo("SUCCEEDED");
        assertThat(jdbc.queryForObject("select count(*) from payment_alloc where payment_id = ?", Integer.class,
            UUID.fromString(paymentId))).isEqualTo(1);
        assertThat(jdbc.queryForObject("select code from booking where id = ?", String.class,
            UUID.fromString(bookingId))).isNotBlank();
    }

    /**
     * SCRUM-445: seats added after a payment started. Paying again charges the new price in a payment of its own; the
     * old one, if Stripe still reports it paid, is refunded and leaves the booking waiting, and the new one confirms it.
     */
    @Test
    void seatsAddedAfterAPaymentStartedArePaidAtTheNewPrice() throws Exception {
        Jwt me = fixtures.tourist();
        Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(2)), 10);
        String bookingId = book(me, trip);
        String oldPayment = pay(me, bookingId);
        mvc.perform(fixtures.as(me, patch("/api/v1/bookings/" + bookingId)
                .contentType(MediaType.APPLICATION_JSON).content("{\"seats\": 4}")))
            .andExpect(status().isOk());

        String newPayment = pay(me, bookingId);

        assertThat(newPayment).isNotEqualTo(oldPayment);
        assertThat(pay(me, bookingId)).as("a second click").isEqualTo(newPayment);
        assertThat(amountOf(newPayment)).isEqualByComparingTo(priceOf(bookingId))
            .isEqualByComparingTo(amountOf(oldPayment).multiply(BigDecimal.TWO));

        report(oldPayment);
        assertThat(paymentStatus(oldPayment)).isEqualTo("REFUNDED");
        assertThat(bookingState(bookingId)).isEqualTo("PENDING_PAYMENT");

        report(newPayment);
        assertThat(paymentStatus(newPayment)).isEqualTo("SUCCEEDED");
        assertThat(bookingState(bookingId)).isEqualTo("CONFIRMED");
    }

    /** BR15: the refusal commits the booking as EXPIRED instead of rolling it back with the error. */
    @Test
    void aRefusedPaymentKeepsTheBookingExpired() throws Exception {
        Jwt me = fixtures.tourist();
        Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(2)), 10);
        String bookingId = book(me, trip);
        jdbc.update("update booking set created_at = ?, expires_at = ? where id = ?",
            Timestamp.from(NOW.minus(Duration.ofMinutes(16))),
            Timestamp.from(NOW.minus(Duration.ofMinutes(1))),
            UUID.fromString(bookingId));

        mvc.perform(fixtures.as(me, post("/api/v1/bookings/" + bookingId + "/payments")
                .contentType(MediaType.APPLICATION_JSON).content("{\"method\": \"CARD\"}")))
            .andExpect(status().isUnprocessableContent());

        assertThat(jdbc.queryForObject("""
                select s.status from booking b join booking_status s on s.id = b.status_id where b.id = ?
                """, String.class, UUID.fromString(bookingId))).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("select count(*) from payment", Integer.class)).isZero();
    }

    /**
     * SCRUM-446 AC1: Stripe's confirmation is not committed yet when the operator starts the trip. The paid booking
     * stays confirmed with its code; another one, never paid, still expires (AC3).
     */
    @Test
    void aPaymentConfirmedWhileTheTripStartsKeepsTheBooking() throws Exception {
        Jwt me = fixtures.tourist();
        Trip trip = tripPayableUntilAfterItsStart();
        Jwt operator = fixtures.operatorOf(trip.getCompany());
        String bookingId = book(me, trip);
        String paymentId = pay(me, bookingId);
        String neverPaidId = book(fixtures.tourist(), trip);
        clock.setInstant(TRIP_START);

        List<Integer> statuses = secondBeforeFirstCommits(() -> confirm(paymentId), () -> start(operator, trip));

        assertThat(statuses).as("confirmation, start").containsExactly(200, 200);
        assertThat(tripState(trip)).isEqualTo("IN_PROGRESS");
        assertThat(bookingState(bookingId)).as("paid booking").isEqualTo("CONFIRMED");
        assertThat(bookingCode(bookingId)).as("code of the paid booking").isNotBlank();
        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");
        assertThat(gateway.allRefunds()).isEmpty();
        assertThat(bookingState(neverPaidId)).as("booking never paid").isEqualTo("EXPIRED");
    }

    /**
     * SCRUM-446 AC2, the other order: the start is not committed yet when Stripe's confirmation arrives. The start
     * counted first, so the confirmation waits for it, finds the booking expired and the payment is refunded in full.
     */
    @Test
    void aPaymentConfirmedBeforeTheStartIsCommittedIsRefundedInFull() throws Exception {
        Jwt me = fixtures.tourist();
        Trip trip = tripPayableUntilAfterItsStart();
        Jwt operator = fixtures.operatorOf(trip.getCompany());
        String bookingId = book(me, trip);
        String paymentId = pay(me, bookingId);
        clock.setInstant(TRIP_START);

        List<Integer> statuses = secondBeforeFirstCommits(() -> start(operator, trip), () -> confirm(paymentId));

        assertThat(statuses).as("start, confirmation").containsExactly(200, 200);
        assertThat(tripState(trip)).isEqualTo("IN_PROGRESS");
        assertThat(bookingState(bookingId)).as("booking").isEqualTo("EXPIRED");
        assertThat(paymentStatus(paymentId)).as("payment").isEqualTo("REFUNDED");
        assertThat(gateway.allRefunds()).as("refunds").singleElement()
            .satisfies(refund -> assertThat(refund.amount()).isEqualByComparingTo("30.00"));
    }

    /** SCRUM-446 AC2: still within the time to pay, so only the start of the trip can refuse the payment. */
    @Test
    void aPaymentConfirmedAfterTheTripStartedIsRefundedInFull() throws Exception {
        Jwt me = fixtures.tourist();
        Trip trip = tripPayableUntilAfterItsStart();
        Jwt operator = fixtures.operatorOf(trip.getCompany());
        String bookingId = book(me, trip);
        String paymentId = pay(me, bookingId);
        clock.setInstant(TRIP_START);
        assertThat(start(operator, trip)).as("start").isEqualTo(200);

        assertThat(confirm(paymentId)).as("confirmation").isEqualTo(200);

        assertThat(bookingState(bookingId)).isEqualTo("EXPIRED");
        assertThat(bookingCode(bookingId)).isNull();
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");
        assertThat(gateway.allRefunds()).singleElement()
            .satisfies(refund -> assertThat(refund.amount()).isEqualByComparingTo("30.00"));
    }

    /**
     * Its company stops bookings 10 minutes before the departure and gives 30 to pay. With the default rules (30 and
     * 15) the time to pay would be over when the trip starts, which would hide what the start does to the booking.
     */
    private Trip tripPayableUntilAfterItsStart() {
        Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, TRIP_START, 10);
        jdbc.update("""
                insert into company_rules (company_id, min_trip_minutes, max_trip_minutes, booking_cutoff_minutes,
                    payment_hold_minutes, min_energy_level, turnaround_gap_minutes)
                values (?, 30, 480, 10, 30, 30, 15)
                """, trip.getCompany().getId());
        jdbc.update("update vehicle set status_id = (select id from vehicle_status where status = 'RESERVED') "
            + "where id = ?", trip.getVehicle().getId());
        return trip;
    }

    /**
     * Does the first request and keeps its transaction open until the second one, in another thread, is done or waits
     * for a database lock of the first; then commits the first. The order is always the same: no luck with the timing.
     */
    private List<Integer> secondBeforeFirstCommits(Callable<Integer> first, Callable<Integer> second)
            throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            List<Integer> statuses = new ArrayList<>();
            Future<Integer> pending = new TransactionTemplate(transactionManager).execute(transaction -> {
                statuses.add(called(first));
                Integer firstConnection = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
                Future<Integer> secondResult = executor.submit(second);
                await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(20))
                    .until(() -> secondResult.isDone() || isWaitingFor(firstConnection));
                return secondResult;
            });
            statuses.add(pending.get(30, TimeUnit.SECONDS));
            return statuses;
        } finally {
            executor.shutdownNow();
        }
    }

    private boolean isWaitingFor(Integer connection) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
            "select exists (select 1 from pg_stat_activity where ? = any(pg_blocking_pids(pid)))", Boolean.class,
            connection));
    }

    private static Integer called(Callable<Integer> request) {
        try {
            return request.call();
        } catch (Exception e) {
            throw new IllegalStateException("The first request failed", e);
        }
    }

    private int confirm(String paymentId) throws Exception {
        String event = StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED, paymentId, 3000);
        return mvc.perform(post(WEBHOOK)
                .contentType(MediaType.APPLICATION_JSON)
                .header("Stripe-Signature", StripeWebhooks.signature(event, SECRET))
                .content(event))
            .andReturn().getResponse().getStatus();
    }

    private int start(Jwt operator, Trip trip) throws Exception {
        return mvc.perform(fixtures.as(operator, put("/api/v1/company/trips/" + trip.getId() + "/state")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"state\": \"IN_PROGRESS\", \"at\": \"" + TRIP_START + "\"}")))
            .andReturn().getResponse().getStatus();
    }

    private String tripState(Trip trip) {
        return jdbc.queryForObject("""
                select s.status from trip t join trip_status s on s.id = t.status_id where t.id = ?
                """, String.class, trip.getId());
    }

    private String bookingState(String bookingId) {
        return jdbc.queryForObject("""
                select s.status from booking b join booking_status s on s.id = b.status_id where b.id = ?
                """, String.class, UUID.fromString(bookingId));
    }

    private String bookingCode(String bookingId) {
        return jdbc.queryForObject("select code from booking where id = ?", String.class,
            UUID.fromString(bookingId));
    }

    /** Stripe reports the payment succeeded; its webhook is accepted. */
    private void report(String paymentId) throws Exception {
        String event = StripeWebhooks.paymentIntentEvent(StripeWebhooks.PAYMENT_SUCCEEDED, paymentId,
            amountOf(paymentId).movePointRight(2).intValueExact());
        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON)
                .header("Stripe-Signature", StripeWebhooks.signature(event, SECRET)).content(event))
            .andExpect(status().isOk());
    }

    private BigDecimal amountOf(String paymentId) {
        return jdbc.queryForObject("select amount from payment where id = ?", BigDecimal.class,
            UUID.fromString(paymentId));
    }

    private BigDecimal priceOf(String bookingId) {
        return jdbc.queryForObject("select price from booking where id = ?", BigDecimal.class,
            UUID.fromString(bookingId));
    }

    private String paymentStatus(String paymentId) {
        return jdbc.queryForObject("select status from payment where id = ?", String.class,
            UUID.fromString(paymentId));
    }

    private String book(Jwt tourist, Trip trip) throws Exception {
        String body = mvc.perform(fixtures.as(tourist, post("/api/v1/bookings").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\": \"" + trip.getId() + "\", \"seats\": 2}")))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String pay(Jwt tourist, String bookingId) throws Exception {
        String body = mvc.perform(fixtures.as(tourist, post("/api/v1/bookings/" + bookingId + "/payments")
                .contentType(MediaType.APPLICATION_JSON).content("{\"method\": \"CARD\"}")))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private List<MockHttpServletResponse> sendAtTheSameTime(String event) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(COPIES);
        try {
            List<Future<MockHttpServletResponse>> pending = new ArrayList<>();
            for (int i = 0; i < COPIES; i++) {
                pending.add(executor.submit((Callable<MockHttpServletResponse>) () -> {
                    start.await();
                    return mvc.perform(post(WEBHOOK)
                            .contentType(MediaType.APPLICATION_JSON)
                            .header("Stripe-Signature", StripeWebhooks.signature(event, SECRET))
                            .content(event))
                        .andReturn().getResponse();
                }));
            }
            start.countDown();
            List<MockHttpServletResponse> responses = new ArrayList<>();
            for (Future<MockHttpServletResponse> response : pending) {
                responses.add(response.get(30, TimeUnit.SECONDS));
            }
            return responses;
        } finally {
            executor.shutdownNow();
        }
    }
}
