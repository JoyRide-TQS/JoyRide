package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.exception.PaymentGatewayException;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.service.payment.PaymentGatewayPort;
import ua.tqs.joyride.support.KeycloakTokens;

/**
 * REST API of online payments (SCRUM-62): {@code POST /api/v1/bookings/{id}/payments} and
 * {@code POST /api/v1/itineraries/{id}/payments}, for tourists. The whole chain runs (security with Keycloak-shaped
 * tokens, controller, service, PostgreSQL) with the fake payment gateway; only the token signature check is mocked
 * and "now" is fixed. The rules are unit tested (PaymentServiceTest); here each kind of answer is checked once.
 * Each test is rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class PaymentControllerIT {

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
    private BookingFixtures fixtures;

    @Autowired
    private PaymentRepository payments;

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager em;

    private Jwt me;
    private Trip trip;

    @BeforeEach
    void setUp() {
        me = fixtures.tourist();
        trip = fixtures.trip(VehicleCategory.MOLICEIRO, BookingControllerIT.NOW.plus(Duration.ofHours(2)), 10);
    }

    // ----- Pay a booking -----

    /** AC1: the payment waits for Stripe; the booking is not confirmed yet (BR24). */
    @Test
    void startsThePaymentOfMyBooking() throws Exception {
        String bookingId = book(me, trip, 2);

        String paymentId = paymentId(pay(me, BOOKINGS + "/" + bookingId + "/payments", CARD)
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.amount").value(30.00))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.clientSecret").value(startsWith("pi_fake_"))));

        assertThat(payments.findById(UUID.fromString(paymentId))).hasValueSatisfying(payment -> {
            assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
            assertThat(payment.getMethod().getMethod()).isEqualTo(PaymentMethodType.CARD);
            assertThat(payment.getExternalId())
                    .isEqualTo(FakePaymentGatewayAdapter.chargeIdOf(UUID.fromString(paymentId)));
            assertThat(payment.getBookings()).extracting(booking -> booking.getId().toString())
                    .containsExactly(bookingId);
        });
        assertThat(bookings.findById(UUID.fromString(bookingId)).orElseThrow().getStatus().getStatus())
                .isEqualTo(BookingState.PENDING_PAYMENT);
    }

    /** A second click while Stripe has not answered: the same payment, never a second charge. */
    @Test
    void askingAgainAnswersTheSamePayment() throws Exception {
        String bookingId = book(me, trip, 2);
        String path = BOOKINGS + "/" + bookingId + "/payments";

        String first = paymentId(pay(me, path, CARD).andExpect(status().isCreated()));
        String second = paymentId(pay(me, path, CARD).andExpect(status().isCreated()));

        assertThat(second).isEqualTo(first);
        assertThat(payments.findAll()).filteredOn(payment -> payment.getBookings().stream()
                .anyMatch(booking -> booking.getId().toString().equals(bookingId))).hasSize(1);
    }

    /** AC4 and BR15: past the 15 minutes to pay, refused; the booking is stored as EXPIRED. */
    @Test
    void anExpiredBookingCannotBePaid() throws Exception {
        String bookingId = book(me, trip, 2);
        madeMinutesAgo(bookingId, 16);

        pay(me, BOOKINGS + "/" + bookingId + "/payments", CARD)
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString("expired")));

        em.flush();
        em.clear();
        assertThat(bookings.findById(UUID.fromString(bookingId)).orElseThrow().getStatus().getStatus())
                .isEqualTo(BookingState.EXPIRED);
    }

    @Test
    void anInPersonMethodIsRefused() throws Exception {
        String bookingId = book(me, trip, 2);

        pay(me, BOOKINGS + "/" + bookingId + "/payments", "{\"method\": \"CASH\"}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(containsString("online")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"method\": null}", "{\"method\": \"BITCOIN\"}"})
    void aMissingOrUnknownMethodIsABadRequest(String body) throws Exception {
        String bookingId = book(me, trip, 2);

        pay(me, BOOKINGS + "/" + bookingId + "/payments", body)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    /** Another tourist's booking is not found, so its existence is not revealed. */
    @Test
    void anotherTouristsBookingIsNotFound() throws Exception {
        String theirs = book(fixtures.tourist(), trip, 2);

        pay(me, BOOKINGS + "/" + theirs + "/payments", CARD)
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    /** Stripe down: 502, and the tourist is told nothing was charged. */
    @Test
    void aGatewayFailureIsABadGateway() throws Exception {
        String bookingId = book(me, trip, 2);
        doThrow(new PaymentGatewayException("Stripe is down", null)).when(gateway).charge(any(), any(), any());

        pay(me, BOOKINGS + "/" + bookingId + "/payments", CARD)
                .andExpect(status().isBadGateway())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString("nothing was charged")))
                .andExpect(jsonPath("$.detail").value(not(containsString("Stripe is down"))));
    }

    // ----- Pay an itinerary -----

    /** AC5 and BR25: one payment for every booking of the itinerary. */
    @Test
    void paysMyItineraryInOneStep() throws Exception {
        Trip first = fixtures.trip(VehicleCategory.MOLICEIRO, BookingControllerIT.NOW.plus(Duration.ofDays(1)), 10);
        Trip second = fixtures.trip(VehicleCategory.MOLICEIRO,
                BookingControllerIT.NOW.plus(Duration.ofDays(1)).plus(Duration.ofHours(2)), 10);
        String itineraryId = bookItinerary(me, first, second);

        String paymentId = paymentId(pay(me, ITINERARIES + "/" + itineraryId + "/payments", CARD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(30.00))
                .andExpect(jsonPath("$.status").value("PENDING")));

        assertThat(payments.findById(UUID.fromString(paymentId)).orElseThrow().getBookings())
                .extracting(booking -> booking.getTrip().getId())
                .containsExactlyInAnyOrder(first.getId(), second.getId());
    }

    @Test
    void anUnknownItineraryIsNotFound() throws Exception {
        pay(me, ITINERARIES + "/" + UUID.randomUUID() + "/payments", CARD)
                .andExpect(status().isNotFound());
    }

    // ----- The cart -----

    /** The cart: my unpaid bookings still in time, each with its trip; an itinerary's bookings carry its id. */
    @Test
    void listsMyCart() throws Exception {
        String single = book(me, trip, 2);
        Trip first = fixtures.trip(VehicleCategory.MOLICEIRO, BookingControllerIT.NOW.plus(Duration.ofDays(1)), 10);
        Trip second = fixtures.trip(VehicleCategory.MOLICEIRO,
                BookingControllerIT.NOW.plus(Duration.ofDays(1)).plus(Duration.ofHours(2)), 10);
        String itineraryId = bookItinerary(me, first, second);
        String expired = book(me, fixtures.trip(VehicleCategory.MOLICEIRO,
                BookingControllerIT.NOW.plus(Duration.ofHours(3)), 10), 1);
        madeMinutesAgo(expired, 16);
        book(fixtures.tourist(), trip, 1);

        mvc.perform(as(me, get(BOOKINGS).param("status", "PENDING_PAYMENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[?(@.id == '%s')].itineraryId", single).value(contains(nullValue())))
                .andExpect(jsonPath("$[?(@.id == '%s')].trip.title", single).value("Test Trip"))
                .andExpect(jsonPath("$[?(@.id == '%s')].trip.companyName", single)
                        .value(contains(trip.getCompany().getName())))
                .andExpect(jsonPath("$[?(@.id == '%s')].trip.vehicleType", single).value("MOLICEIRO"))
                .andExpect(jsonPath("$[?(@.id == '%s')].price", single).value(30.00))
                .andExpect(jsonPath("$[?(@.id == '%s')].expiresAt", single).value("2026-12-01T09:15:00Z"))
                .andExpect(jsonPath("$[?(@.itineraryId == '%s')].trip.id", itineraryId)
                        .value(containsInAnyOrder(first.getId().toString(), second.getId().toString())));

        mvc.perform(as(me, get(BOOKINGS).param("status", "EXPIRED")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(contains(expired)));
    }

    @Test
    void anUnknownStatusIsABadRequest() throws Exception {
        mvc.perform(as(me, get(BOOKINGS).param("status", "IN_CART")))
                .andExpect(status().isBadRequest());
    }

    /** Checkout: single trips and a whole itinerary in one payment. */
    @Test
    void paysMyCartInOnePayment() throws Exception {
        String single = book(me, trip, 2);
        Trip first = fixtures.trip(VehicleCategory.MOLICEIRO, BookingControllerIT.NOW.plus(Duration.ofDays(1)), 10);
        Trip second = fixtures.trip(VehicleCategory.MOLICEIRO,
                BookingControllerIT.NOW.plus(Duration.ofDays(1)).plus(Duration.ofHours(2)), 10);
        String itineraryId = bookItinerary(me, first, second);
        List<String> itsBookings = bookingsOf(itineraryId);

        String paymentId = paymentId(payCart(me, single, itsBookings.get(0), itsBookings.get(1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(60.00))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.clientSecret").value(startsWith("pi_fake_"))));

        assertThat(payments.findById(UUID.fromString(paymentId)).orElseThrow().getBookings())
                .extracting(booking -> booking.getId().toString())
                .containsExactlyInAnyOrder(single, itsBookings.get(0), itsBookings.get(1));
    }

    /** BR25: an itinerary is paid with all its trips. */
    @Test
    void partOfAnItineraryCannotBePaid() throws Exception {
        Trip first = fixtures.trip(VehicleCategory.MOLICEIRO, BookingControllerIT.NOW.plus(Duration.ofDays(1)), 10);
        Trip second = fixtures.trip(VehicleCategory.MOLICEIRO,
                BookingControllerIT.NOW.plus(Duration.ofDays(1)).plus(Duration.ofHours(2)), 10);
        String itineraryId = bookItinerary(me, first, second);

        payCart(me, bookingsOf(itineraryId).get(0))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(containsString("itinerary")));
    }

    @Test
    void anEmptyCartIsABadRequest() throws Exception {
        pay(me, "/api/v1/payments", "{\"method\": \"CARD\", \"bookingIds\": []}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void aCartWithAnotherTouristsBookingIsNotFound() throws Exception {
        String mine = book(me, trip, 1);
        String theirs = book(fixtures.tourist(), trip, 1);

        payCart(me, mine, theirs).andExpect(status().isNotFound());
    }

    // ----- Read a payment -----

    /** The payment page asks for it until Stripe's report has confirmed the bookings. */
    @Test
    void answersMyPaymentWithItsBookings() throws Exception {
        String bookingId = book(me, trip, 2);
        String paymentId = paymentId(pay(me, BOOKINGS + "/" + bookingId + "/payments", CARD));

        mvc.perform(as(me, get("/api/v1/payments/" + paymentId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(paymentId))
                .andExpect(jsonPath("$.amount").value(30.00))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.clientSecret").doesNotExist())
                .andExpect(jsonPath("$.bookings[0].id").value(bookingId))
                .andExpect(jsonPath("$.bookings[0].status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.bookings[0].code").value(nullValue()))
                .andExpect(jsonPath("$.bookings[0].tripTitle").value("Test Trip"))
                .andExpect(jsonPath("$.bookings[0].price").value(30.00));
    }

    @Test
    void anotherTouristsPaymentIsNotFound() throws Exception {
        Jwt someoneElse = fixtures.tourist();
        String theirPayment = paymentId(pay(someoneElse, BOOKINGS + "/" + book(someoneElse, trip, 1) + "/payments",
                CARD));

        mvc.perform(as(me, get("/api/v1/payments/" + theirPayment))).andExpect(status().isNotFound());
    }

    // ----- Who can pay -----

    @Test
    void nobodyLoggedInIsUnauthorized() throws Exception {
        String bookingId = book(me, trip, 2);

        mvc.perform(post(BOOKINGS + "/" + bookingId + "/payments")
                        .contentType(MediaType.APPLICATION_JSON).content(CARD))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anOperatorCannotPay() throws Exception {
        String bookingId = book(me, trip, 2);
        String sub = UUID.randomUUID().toString();
        Jwt operator = KeycloakTokens.accessToken(sub, sub + "@example.test", KeycloakTokens.ADULT_BIRTH_DATE,
                "OPERATOR");

        pay(operator, BOOKINGS + "/" + bookingId + "/payments", CARD).andExpect(status().isForbidden());
    }

    // ----- Helpers -----

    private ResultActions pay(Jwt user, String path, String body) throws Exception {
        return mvc.perform(as(user, post(path).contentType(MediaType.APPLICATION_JSON).content(body)));
    }

    private ResultActions payCart(Jwt user, String... bookingIds) throws Exception {
        String ids = String.join("\", \"", bookingIds);
        return pay(user, "/api/v1/payments", "{\"method\": \"CARD\", \"bookingIds\": [\"" + ids + "\"]}");
    }

    /** The bookings made by booking this itinerary. */
    private List<String> bookingsOf(String itineraryId) {
        em.flush();
        return jdbc.queryForList("select id from booking where itinerary_id = ? order by id", UUID.class,
                UUID.fromString(itineraryId)).stream().map(UUID::toString).toList();
    }

    private static String paymentId(ResultActions paid) throws Exception {
        return JsonPath.read(paid.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String book(Jwt tourist, Trip trip, int seats) throws Exception {
        String body = mvc.perform(as(tourist, post(BOOKINGS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripId\": \"" + trip.getId() + "\", \"seats\": " + seats + "}")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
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

    /**
     * The booking was made this long ago (its creation time cannot be changed through JPA), with the default 15
     * minutes to pay from then (SCRUM-70: a booking keeps its own deadline).
     */
    private void madeMinutesAgo(String bookingId, int minutes) {
        em.flush();
        Instant madeAt = BookingControllerIT.NOW.minus(Duration.ofMinutes(minutes));
        jdbc.update("update booking set created_at = ?, expires_at = ? where id = ?",
                Timestamp.from(madeAt), Timestamp.from(madeAt.plus(Duration.ofMinutes(15))),
                UUID.fromString(bookingId));
        em.clear();
    }

    /** The request carries this user's access token, which the mocked decoder accepts. */
    private MockHttpServletRequestBuilder as(Jwt token, MockHttpServletRequestBuilder request) {
        when(jwtDecoder.decode(token.getTokenValue())).thenReturn(token);
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token.getTokenValue());
    }
}
