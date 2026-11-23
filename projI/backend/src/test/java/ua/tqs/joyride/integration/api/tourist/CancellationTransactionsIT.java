package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.service.payment.PaymentGatewayPort;
import ua.tqs.joyride.service.payment.PaymentService;

/**
 * Cancellations (SCRUM-61) whose transactions really commit (no rollback, unlike CancellationControllerIT), so what is
 * checked is what stays in the database when requests run at the same time: a booking is cancelled, and refunded,
 * once; and a booking cancelled while Stripe reports its payment is never left CONFIRMED, and its money goes back
 * exactly once, whichever arrives first. The data is deleted afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class CancellationTransactionsIT {

    /** The same cancellation sent several times at once (e.g. a double click, or two tabs). */
    private static final int COPIES = 4;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoSpyBean
    private PaymentGatewayPort gateway;

    @Autowired
    private PaymentService payments;

    @Autowired
    private BookingFixtures fixtures;

    @Autowired
    private JdbcTemplate jdbc;

    private Jwt me;
    private Trip trip;

    @BeforeEach
    void setUp() {
        me = fixtures.tourist();
        when(jwtDecoder.decode(me.getTokenValue())).thenReturn(me);
        trip = fixtures.trip(VehicleCategory.MOLICEIRO, BookingControllerIT.NOW.plus(Duration.ofDays(3)), 10);
        clearInvocations(gateway);
    }

    @AfterEach
    void deleteData() {
        jdbc.update("delete from refund");
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
        fixtures.deleteCreated();
    }

    /** One cancellation wins; the others find the booking CANCELLED. One refund, asked of Stripe once. */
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
        verify(gateway, times(1)).refund(any(), any(), any());
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");
    }

    /**
     * The tourist cancels while Stripe reports the payment of the same booking. If the report comes first, the
     * booking is confirmed and then cancelled (refunded in full, three days ahead); if the cancellation comes first,
     * the report is rejected and the payment refunded. Either way the booking ends CANCELLED, never CONFIRMED, and
     * the money goes back exactly once. Repeated, so both orders are likely to happen.
     */
    @RepeatedTest(5)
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
        verify(gateway, times(1)).refund(any(), any(), any());
    }

    // ----- Helpers -----

    private String book() throws Exception {
        String body = mvc.perform(as(me, post("/api/v1/bookings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripId\": \"" + trip.getId() + "\", \"seats\": 2}")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String startPayment(String bookingId) throws Exception {
        String body = mvc.perform(as(me, post("/api/v1/bookings/" + bookingId + "/payments")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"method\": \"CARD\"}")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private MockHttpServletRequestBuilder cancellation(String bookingId) {
        return as(me, post("/api/v1/bookings/" + bookingId + "/cancellation"));
    }

    /** The same task, {@code copies} times, released together by a latch. */
    private static <T> List<T> atTheSameTime(int copies, Callable<T> task) throws Exception {
        List<Callable<T>> tasks = new ArrayList<>();
        for (int i = 0; i < copies; i++) {
            tasks.add(task);
        }
        return atTheSameTime(copies, tasks);
    }

    /** These tasks, each on its own thread, released together by a latch; their results in the same order. */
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

    /** The request carries this user's access token, which the mocked decoder accepts (stubbed in setUp). */
    private static MockHttpServletRequestBuilder as(Jwt token, MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token.getTokenValue());
    }
}
