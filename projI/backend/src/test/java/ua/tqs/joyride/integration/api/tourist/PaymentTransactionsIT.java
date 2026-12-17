package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.ApiTestConfiguration;
import ua.tqs.joyride.support.StripeWebhooks;

/**
 * Online payments (SCRUM-62) whose transactions really commit (no rollback, unlike {@link PaymentControllerIT}):
 * concurrent duplicate webhooks confirm once (BR24), and a refused payment keeps the booking EXPIRED (BR15).
 */
@ApiIntegrationTest
class PaymentTransactionsIT {

    private static final String SECRET = ApiTestConfiguration.STRIPE_WEBHOOK_SECRET;
    private static final String WEBHOOK = "/api/v1/payments/webhook";
    private static final Instant NOW = ApiTestConfiguration.NOW;
    private static final int COPIES = 4;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void deleteData() {
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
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
        assertThat(bookingStatus(bookingId)).isEqualTo("PENDING_PAYMENT");

        report(newPayment);
        assertThat(paymentStatus(newPayment)).isEqualTo("SUCCEEDED");
        assertThat(bookingStatus(bookingId)).isEqualTo("CONFIRMED");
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

    private String bookingStatus(String bookingId) {
        return jdbc.queryForObject("""
                select s.status from booking b join booking_status s on s.id = b.status_id where b.id = ?
                """, String.class, UUID.fromString(bookingId));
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
