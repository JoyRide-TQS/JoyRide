package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.adapter.payment.FakePaymentGatewayAdapter;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.exception.PaymentGatewayException;
import ua.tqs.joyride.service.payment.PaymentGatewayPort;
import ua.tqs.joyride.service.payment.PaymentService;
import ua.tqs.joyride.support.KeycloakTokens;

/**
 * REST API of cancellations (SCRUM-61): {@code POST /api/v1/bookings/{id}/cancellation} and
 * {@code POST /api/v1/itineraries/{id}/cancellation}, for tourists. The whole chain runs (security with
 * Keycloak-shaped tokens, controller, service, PostgreSQL, the locking queries) with the fake payment gateway,
 * watched; only the token signature check is mocked and "now" is fixed. Bookings are paid as in SCRUM-62: the
 * payment is started through the API and Stripe's success is reported to {@link PaymentService}. The rules are unit
 * tested (CancellationServiceTest, RefundPolicyTest); here each kind of answer is checked once. Each test is rolled
 * back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class CancellationControllerIT {

    private static final Instant NOW = BookingControllerIT.NOW;
    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String ITINERARIES = "/api/v1/itineraries";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final String CARD = "{\"method\": \"CARD\"}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    /** The fake gateway, watched (and made to fail in one test). */
    @MockitoSpyBean
    private PaymentGatewayPort gateway;

    @Autowired
    private PaymentService payments;

    @Autowired
    private BookingFixtures fixtures;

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

    // ----- Cancel a booking -----

    /** AC5: no refund, nothing asked of the gateway; the booking is kept as CANCELLED. */
    @Test
    void cancelsMyUnpaidBooking() throws Exception {
        String bookingId = book(me, inThreeDays, 2);

        cancel(me, BOOKINGS + "/" + bookingId)
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.bookings.length()").value(1))
                .andExpect(jsonPath("$.bookings[0].id").value(bookingId))
                .andExpect(jsonPath("$.bookings[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$.bookings[0].refundPercent").value(0))
                .andExpect(jsonPath("$.bookings[0].refundAmount").value(0.0))
                .andExpect(jsonPath("$.totalRefund").value(0.0));

        assertThat(stateOf(bookingId)).isEqualTo("CANCELLED");
        verify(gateway, never()).refund(any(), any(), any());
    }

    /** AC1 (BR16): three days ahead, all of it goes back to the payment's charge, once (idempotency key). */
    @Test
    void refundsMyPaidBookingInFull() throws Exception {
        String bookingId = book(me, inThreeDays, 2);
        String paymentId = payAndConfirm(BOOKINGS + "/" + bookingId);

        cancel(me, BOOKINGS + "/" + bookingId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$.bookings[0].refundPercent").value(100))
                .andExpect(jsonPath("$.bookings[0].refundAmount").value(30.00))
                .andExpect(jsonPath("$.totalRefund").value(30.00));

        verify(gateway).refund(eq(FakePaymentGatewayAdapter.chargeIdOf(UUID.fromString(paymentId))),
                argThat(amount -> amount.compareTo(new BigDecimal("30.00")) == 0), eq("cancel-" + bookingId));
        assertThat(stateOf(bookingId)).isEqualTo("CANCELLED");
        assertThat(refunded(bookingId)).isEqualByComparingTo("30.00");
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");
    }

    /** AC1 (BR16): ten hours ahead, half; the payment is not refunded whole, so it stays SUCCEEDED. */
    @Test
    void refundsHalfOfMyPaidBookingLessThanADayAhead() throws Exception {
        Trip inTenHours = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(10)), 10);
        String bookingId = book(me, inTenHours, 1);
        String paymentId = payAndConfirm(BOOKINGS + "/" + bookingId);

        cancel(me, BOOKINGS + "/" + bookingId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings[0].refundPercent").value(50))
                .andExpect(jsonPath("$.bookings[0].refundAmount").value(7.50));

        assertThat(refunded(bookingId)).isEqualByComparingTo("7.50");
        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");
    }

    /** AC6: already cancelled; the reason is in the detail and nothing more is refunded. */
    @Test
    void aBookingAlreadyCancelledIsRefused() throws Exception {
        String bookingId = book(me, inThreeDays, 2);
        payAndConfirm(BOOKINGS + "/" + bookingId);
        cancel(me, BOOKINGS + "/" + bookingId).andExpect(status().isOk());

        cancel(me, BOOKINGS + "/" + bookingId)
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString("CANCELLED")));

        assertThat(refunded(bookingId)).isEqualByComparingTo("30.00");
    }

    @Test
    void anotherTouristsBookingIsNotFound() throws Exception {
        String theirs = book(fixtures.tourist(), inThreeDays, 1);

        cancel(me, BOOKINGS + "/" + theirs).andExpect(status().isNotFound());
        assertThat(stateOf(theirs)).isEqualTo("PENDING_PAYMENT");
    }

    /** Stripe cannot be reached: 502, and nothing changes (the booking stays paid, no refund is recorded). */
    @Test
    void whenTheGatewayFailsNothingIsCancelled() throws Exception {
        String bookingId = book(me, inThreeDays, 2);
        payAndConfirm(BOOKINGS + "/" + bookingId);
        doThrow(new PaymentGatewayException("Stripe is down", null)).when(gateway).refund(any(), any(), any());

        cancel(me, BOOKINGS + "/" + bookingId)
                .andExpect(status().isBadGateway())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

        em.clear();
        assertThat(stateOf(bookingId)).isEqualTo("CONFIRMED");
        assertThat(refunded(bookingId)).isZero();
    }

    // ----- Itineraries -----

    /** AC3: one trip of a paid itinerary; the other stays CONFIRMED and the itinerary BOOKED. */
    @Test
    void cancelsOneTripOfMyPaidItinerary() throws Exception {
        String itineraryId = bookItinerary(me, inThreeDays, laterThat(inThreeDays));
        payAndConfirm(ITINERARIES + "/" + itineraryId);
        List<String> trips = bookingsOf(itineraryId);

        cancel(me, BOOKINGS + "/" + trips.get(0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings.length()").value(1))
                .andExpect(jsonPath("$.bookings[0].refundAmount").value(15.00));

        assertThat(stateOf(trips.get(1))).isEqualTo("CONFIRMED");
        assertThat(itineraryStatus(itineraryId)).isEqualTo("BOOKED");
    }

    /** AC4: every trip of the itinerary, in one request; the itinerary becomes CANCELLED. */
    @Test
    void cancelsMyWholePaidItinerary() throws Exception {
        String itineraryId = bookItinerary(me, inThreeDays, laterThat(inThreeDays));
        String paymentId = payAndConfirm(ITINERARIES + "/" + itineraryId);

        cancel(me, ITINERARIES + "/" + itineraryId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings.length()").value(2))
                .andExpect(jsonPath("$.bookings[*].status").value(
                        everyItem(is("CANCELLED"))))
                .andExpect(jsonPath("$.totalRefund").value(30.00));

        assertThat(bookingsOf(itineraryId)).allSatisfy(id -> assertThat(stateOf(id)).isEqualTo("CANCELLED"));
        assertThat(itineraryStatus(itineraryId)).isEqualTo("CANCELLED");
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");
    }

    /** In the cart: a trip of the itinerary is removed, and the rest is still paid in one step (BR25). */
    @Test
    void theRestOfAnItineraryIsPaidAfterOneTripIsCancelledInTheCart() throws Exception {
        String itineraryId = bookItinerary(me, inThreeDays, laterThat(inThreeDays));
        List<String> trips = bookingsOf(itineraryId);
        cancel(me, BOOKINGS + "/" + trips.get(0)).andExpect(status().isOk());

        pay(ITINERARIES + "/" + itineraryId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(15.00));
    }

    @Test
    void anotherTouristsItineraryIsNotFound() throws Exception {
        Jwt someoneElse = fixtures.tourist();
        String theirs = bookItinerary(someoneElse, inThreeDays);

        cancel(me, ITINERARIES + "/" + theirs).andExpect(status().isNotFound());
    }

    // ----- Who can cancel -----

    @Test
    void nobodyLoggedInIsUnauthorized() throws Exception {
        String bookingId = book(me, inThreeDays, 2);

        mvc.perform(post(BOOKINGS + "/" + bookingId + "/cancellation")).andExpect(status().isUnauthorized());
    }

    @Test
    void anOperatorCannotCancel() throws Exception {
        String bookingId = book(me, inThreeDays, 2);
        String sub = UUID.randomUUID().toString();
        Jwt operator = KeycloakTokens.accessToken(sub, sub + "@example.test", KeycloakTokens.ADULT_BIRTH_DATE,
                "OPERATOR");

        cancel(operator, BOOKINGS + "/" + bookingId).andExpect(status().isForbidden());
        assertThat(stateOf(bookingId)).isEqualTo("PENDING_PAYMENT");
    }

    // ----- Helpers -----

    /** {@code POST <booking or itinerary>/cancellation}. */
    private ResultActions cancel(Jwt user, String resource) throws Exception {
        return mvc.perform(as(user, post(resource + "/cancellation")));
    }

    /** Starts my payment of the booking or itinerary. */
    private ResultActions pay(String resource) throws Exception {
        return mvc.perform(as(me, post(resource + "/payments").contentType(MediaType.APPLICATION_JSON).content(CARD)));
    }

    /** Pays the booking or itinerary: the payment is started, then Stripe reports it succeeded. */
    private String payAndConfirm(String resource) throws Exception {
        String body = pay(resource).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String paymentId = JsonPath.read(body, "$.id");
        payments.paymentConfirmed(UUID.fromString(paymentId));
        return paymentId;
    }

    private String book(Jwt tourist, Trip trip, int seats) throws Exception {
        String body = mvc.perform(as(tourist, post(BOOKINGS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripId\": \"" + trip.getId() + "\", \"seats\": " + seats + "}")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    /** A trip two hours after this one (BR13: they do not overlap). */
    private Trip laterThat(Trip trip) {
        return fixtures.trip(VehicleCategory.MOLICEIRO, trip.getScheduledStart().plus(Duration.ofHours(2)), 10);
    }

    /** Builds and books an itinerary of one person with these trips (SCRUM-60). */
    private String bookItinerary(Jwt tourist, Trip... trips) throws Exception {
        mvc.perform(as(tourist, post(ITINERARIES).contentType(MediaType.APPLICATION_JSON).content("{\"seats\": 1}")))
                .andExpect(status().isCreated());
        for (Trip added : trips) {
            mvc.perform(as(tourist, post(ITINERARIES + "/draft/trips").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"tripId\": \"" + added.getId() + "\"}")))
                    .andExpect(status().isOk());
        }
        String body = mvc.perform(as(tourist, post(ITINERARIES + "/draft/bookings")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    /** The bookings made by booking this itinerary, in the order of their trips. */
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

    /** The request carries this user's access token, which the mocked decoder accepts. */
    private MockHttpServletRequestBuilder as(Jwt token, MockHttpServletRequestBuilder request) {
        when(jwtDecoder.decode(token.getTokenValue())).thenReturn(token);
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token.getTokenValue());
    }
}
