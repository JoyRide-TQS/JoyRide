package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.support.StripeWebhooks;

/**
 * Online payments (SCRUM-62) whose transactions really commit (no rollback, unlike PaymentControllerIT), so what is
 * checked is what stays in the database: the lock that lets two identical webhooks arriving together confirm a
 * booking only once (AC3, BR24), and a refused payment that keeps the booking EXPIRED (BR15). The data is deleted
 * afterwards.
 */
@SpringBootTest(properties = "joyride.payments.stripe.webhook-secret=" + PaymentTransactionsIT.SECRET)
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class PaymentTransactionsIT {

    /** Made up for this test; not a Stripe secret. */
    static final String SECRET = "whsec_transactions_it_only";

    private static final String WEBHOOK = "/api/v1/payments/webhook";

    /** Stripe retrying while the first delivery is still being handled; more copies make a race more likely. */
    private static final int COPIES = 4;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private BookingFixtures fixtures;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void deleteData() {
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
        fixtures.deleteCreated();
    }

    /** AC3 and BR24: the same event several times at once: one confirmation, one code, one allocation. */
    @Test
    void theSameWebhookArrivingTogetherConfirmsTheBookingOnce() throws Exception {
        Jwt me = fixtures.tourist();
        Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, BookingControllerIT.NOW.plus(Duration.ofHours(2)), 10);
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

    /** BR15: the refusal is committed with the booking marked EXPIRED, not rolled back with the error. */
    @Test
    void aRefusedPaymentKeepsTheBookingExpired() throws Exception {
        Jwt me = fixtures.tourist();
        Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, BookingControllerIT.NOW.plus(Duration.ofHours(2)), 10);
        String bookingId = book(me, trip);
        // Made 16 minutes ago, with the default 15 minutes to pay (SCRUM-70: a booking keeps its own deadline)
        jdbc.update("update booking set created_at = ?, expires_at = ? where id = ?",
                Timestamp.from(BookingControllerIT.NOW.minus(Duration.ofMinutes(16))),
                Timestamp.from(BookingControllerIT.NOW.minus(Duration.ofMinutes(1))),
                UUID.fromString(bookingId));

        mvc.perform(as(me, post("/api/v1/bookings/" + bookingId + "/payments")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"method\": \"CARD\"}")))
                .andExpect(status().isUnprocessableContent());

        assertThat(jdbc.queryForObject("""
                select s.status from booking b join booking_status s on s.id = b.status_id where b.id = ?
                """, String.class, UUID.fromString(bookingId))).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("select count(*) from payment", Integer.class)).isZero();
    }

    // ----- Helpers -----

    private String book(Jwt tourist, Trip trip) throws Exception {
        String body = mvc.perform(as(tourist, post("/api/v1/bookings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripId\": \"" + trip.getId() + "\", \"seats\": 2}")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String pay(Jwt tourist, String bookingId) throws Exception {
        String body = mvc.perform(as(tourist, post("/api/v1/bookings/" + bookingId + "/payments")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"method\": \"CARD\"}")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    /** Every copy is signed and released together by a latch. */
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

    private MockHttpServletRequestBuilder as(Jwt token, MockHttpServletRequestBuilder request) {
        when(jwtDecoder.decode(token.getTokenValue())).thenReturn(token);
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token.getTokenValue());
    }
}
