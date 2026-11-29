package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.adapter.payment.FakePaymentGatewayAdapter;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.exception.PaymentGatewayException;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.ApiTestConfiguration;
import ua.tqs.joyride.support.RecordingPaymentGateway;

/**
 * REST API of online payments and cart checkout (SCRUM-62): {@code /api/v1/bookings/{id}/payments},
 * {@code /api/v1/itineraries/{id}/payments}, {@code /api/v1/payments} and {@code GET /api/v1/bookings?status=...}.
 * Business rules are unit-tested in {@code PaymentServiceTest}; real commits and concurrent webhooks live in
 * {@link PaymentTransactionsIT}.
 */
@ApiIntegrationTest
@Transactional
class PaymentControllerIT {

    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String ITINERARIES = "/api/v1/itineraries";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final String CARD = "{\"method\": \"CARD\"}";
    private static final Instant NOW = ApiTestConfiguration.NOW;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private RecordingPaymentGateway gateway;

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
        trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(2)), 10);
    }

    @Test
    void startsReusesAndReadsPendingPaymentForBooking() throws Exception {
        String bookingId = book(me, trip, 2);
        String path = BOOKINGS + "/" + bookingId + "/payments";

        String paymentId = paymentId(pay(me, path, CARD)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.amount").value(30.00))
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andExpect(jsonPath("$.clientSecret").value(startsWith("pi_fake_"))));

        // Second click reuses the same pending payment
        assertThat(paymentId(pay(me, path, CARD).andExpect(status().isCreated()))).isEqualTo(paymentId);

        assertThat(payments.findById(UUID.fromString(paymentId))).hasValueSatisfying(p -> {
            assertThat(p.getStatus()).isEqualTo(PaymentStatus.PENDING);
            assertThat(p.getMethod().getMethod()).isEqualTo(PaymentMethodType.CARD);
            assertThat(p.getExternalId()).isEqualTo(FakePaymentGatewayAdapter.chargeIdOf(UUID.fromString(paymentId)));
        });

        mvc.perform(fixtures.as(me, get("/api/v1/payments/" + paymentId)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(paymentId))
            .andExpect(jsonPath("$.clientSecret").doesNotExist())
            .andExpect(jsonPath("$.bookings[0].id").value(bookingId))
            .andExpect(jsonPath("$.bookings[0].code").value(nullValue()));
    }

    @Test
    void listsCartAndPaysItineraryOrMixedCartInOnePayment() throws Exception {
        String single = book(me, trip, 2);
        Trip first = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(1)), 10);
        Trip second = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(1)).plus(Duration.ofHours(2)),
            10);
        String itineraryId = bookItinerary(me, first, second);
        String expired = book(me, fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(3)), 10), 1);
        madeMinutesAgo(expired, 16);
        String someoneElses = book(fixtures.tourist(), trip, 1);

        mvc.perform(fixtures.as(me, get(BOOKINGS).param("status", "PENDING_PAYMENT")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(3))
            .andExpect(jsonPath("$[*].id", not(hasItem(someoneElses))))
            .andExpect(jsonPath("$[?(@.id == '%s')].itineraryId", single).value(contains(nullValue())))
            .andExpect(jsonPath("$[?(@.itineraryId == '%s')].trip.id", itineraryId)
                .value(containsInAnyOrder(first.getId().toString(), second.getId().toString())));

        mvc.perform(fixtures.as(me, get(BOOKINGS).param("status", "EXPIRED")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id").value(contains(expired)));

        // Partial itinerary in cart is refused (BR25)
        List<String> itsBookings = bookingsOf(itineraryId);
        payCart(me, itsBookings.getFirst())
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("itinerary")));

        // Whole itinerary + single booking paid together
        String paymentId = paymentId(payCart(me, single, itsBookings.get(0), itsBookings.get(1))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.amount").value(60.00)));
        assertThat(payments.findById(UUID.fromString(paymentId)).orElseThrow().getBookings())
            .extracting(b -> b.getId().toString())
            .containsExactlyInAnyOrder(single, itsBookings.get(0), itsBookings.get(1));

        // Direct itinerary payment endpoint also works
        Trip third = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(2)), 10);
        Trip fourth = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(2)).plus(Duration.ofHours(2)),
            10);
        String anotherItinerary = bookItinerary(me, third, fourth);
        pay(me, ITINERARIES + "/" + anotherItinerary + "/payments", CARD)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.amount").value(30.00));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"method\": null}", "{\"method\": \"BITCOIN\"}"})
    void refusesInvalidPaymentMethodPayloads(String body) throws Exception {
        String bookingId = book(me, trip, 2);
        pay(me, BOOKINGS + "/" + bookingId + "/payments", body)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    @Test
    void mapsBadCartStatusExpiredBookingInPersonMethodAndGatewayFailure() throws Exception {
        mvc.perform(fixtures.as(me, get(BOOKINGS).param("status", "IN_CART"))).andExpect(status().isBadRequest());
        pay(me, "/api/v1/payments", "{\"method\": \"CARD\", \"bookingIds\": []}").andExpect(status().isBadRequest());

        String bookingId = book(me, trip, 2);
        pay(me, BOOKINGS + "/" + bookingId + "/payments", "{\"method\": \"CASH\"}")
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("online")));

        // Gateway failure -> 502 without leaking internal error text
        gateway.failNextCharge(new PaymentGatewayException("Stripe is down", null));
        pay(me, BOOKINGS + "/" + bookingId + "/payments", CARD)
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.detail", containsString("nothing was charged")))
            .andExpect(jsonPath("$.detail", not(containsString("Stripe is down"))));

        // Expired booking -> 422 and status updated to EXPIRED
        madeMinutesAgo(bookingId, 16);
        pay(me, BOOKINGS + "/" + bookingId + "/payments", CARD)
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("expired")));
        em.flush();
        em.clear();
        assertThat(bookings.findById(UUID.fromString(bookingId)).orElseThrow().getStatus().getStatus())
            .isEqualTo(BookingState.EXPIRED);
    }

    @Test
    void enforcesOwnershipNotFoundAndTouristRole() throws Exception {
        Jwt someoneElse = fixtures.tourist();
        String theirs = book(someoneElse, trip, 1);
        String theirPayment = paymentId(pay(someoneElse, BOOKINGS + "/" + theirs + "/payments", CARD));

        pay(me, BOOKINGS + "/" + theirs + "/payments", CARD).andExpect(status().isNotFound());
        payCart(me, book(me, trip, 1), theirs).andExpect(status().isNotFound());
        pay(me, ITINERARIES + "/" + UUID.randomUUID() + "/payments", CARD).andExpect(status().isNotFound());
        mvc.perform(fixtures.as(me, get("/api/v1/payments/" + theirPayment))).andExpect(status().isNotFound());

        mvc.perform(post(BOOKINGS + "/" + theirs + "/payments").contentType(MediaType.APPLICATION_JSON).content(CARD))
            .andExpect(status().isUnauthorized());
        pay(fixtures.tokenFor(UUID.randomUUID().toString(), "OPERATOR"), BOOKINGS + "/" + theirs + "/payments", CARD)
            .andExpect(status().isForbidden());
    }

    private ResultActions pay(Jwt user, String path, String body) throws Exception {
        return mvc.perform(fixtures.as(user, post(path).contentType(MediaType.APPLICATION_JSON).content(body)));
    }

    private ResultActions payCart(Jwt user, String... bookingIds) throws Exception {
        String ids = String.join("\", \"", bookingIds);
        return pay(user, "/api/v1/payments", "{\"method\": \"CARD\", \"bookingIds\": [\"" + ids + "\"]}");
    }

    private List<String> bookingsOf(String itineraryId) {
        em.flush();
        return jdbc.queryForList("select id from booking where itinerary_id = ? order by id", UUID.class,
            UUID.fromString(itineraryId)).stream().map(UUID::toString).toList();
    }

    private static String paymentId(ResultActions paid) throws Exception {
        return JsonPath.read(paid.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String book(Jwt tourist, Trip target, int seats) throws Exception {
        String body = mvc.perform(fixtures.as(tourist, post(BOOKINGS).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\": \"" + target.getId() + "\", \"seats\": " + seats + "}")))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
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

    private void madeMinutesAgo(String bookingId, int minutes) {
        em.flush();
        Instant madeAt = NOW.minus(Duration.ofMinutes(minutes));
        jdbc.update("update booking set created_at = ?, expires_at = ? where id = ?",
            Timestamp.from(madeAt), Timestamp.from(madeAt.plus(Duration.ofMinutes(15))),
            UUID.fromString(bookingId));
        em.clear();
    }
}
