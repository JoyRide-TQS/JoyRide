package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.service.payment.PaymentService;
import ua.tqs.joyride.support.KeycloakTokens;

/**
 * REST API of the tourist dashboard (SCRUM-68): {@code GET /api/v1/dashboard}. The whole chain runs (security with
 * Keycloak-shaped tokens, controller, service, PostgreSQL) with the fake payment gateway; only the token signature
 * check is mocked and "now" is fixed. Bookings are made, paid and cancelled through the API, as the web UI does. The
 * rules are unit tested (DashboardRulesTest, ChargeHistoryTest, DashboardServiceTest); here each part of the answer
 * is checked against the database once. Each test is rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class DashboardControllerIT {

    private static final Instant NOW = BookingControllerIT.NOW;
    private static final String DASHBOARD = "/api/v1/dashboard";
    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String ITINERARIES = "/api/v1/itineraries";
    private static final String CARD = "{\"method\": \"CARD\"}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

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

    // ----- Bookings -----

    /** AC1 and AC2: a paid trip to take, with its payment and what cancelling it now gives back (BR16). */
    @Test
    void showsMyPaidBookingToTake() throws Exception {
        String bookingId = book(me, inThreeDays, 2);
        String paymentId = payAndConfirm(BOOKINGS + "/" + bookingId);

        dashboard(me)
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.bookings.active", hasSize(1)))
                .andExpect(jsonPath("$.bookings.active[0].id").value(bookingId))
                .andExpect(jsonPath("$.bookings.active[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$.bookings.active[0].seats").value(2))
                .andExpect(jsonPath("$.bookings.active[0].price").value(30.00))
                .andExpect(jsonPath("$.bookings.active[0].code").isNotEmpty())
                .andExpect(jsonPath("$.bookings.active[0].itineraryId").doesNotExist())
                .andExpect(jsonPath("$.bookings.active[0].trip.id").value(inThreeDays.getId().toString()))
                .andExpect(jsonPath("$.bookings.active[0].trip.title").value(inThreeDays.getTitle()))
                .andExpect(jsonPath("$.bookings.active[0].trip.companyName")
                        .value(inThreeDays.getCompany().getName()))
                .andExpect(jsonPath("$.bookings.active[0].payment.id").value(paymentId))
                .andExpect(jsonPath("$.bookings.active[0].payment.amount").value(30.00))
                .andExpect(jsonPath("$.bookings.active[0].payment.method").value("CARD"))
                .andExpect(jsonPath("$.bookings.active[0].payment.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.bookings.active[0].cancellable").value(true))
                .andExpect(jsonPath("$.bookings.active[0].refundPercentNow").value(100))
                .andExpect(jsonPath("$.bookings.past", empty()))
                .andExpect(jsonPath("$.bookings.itineraries", empty()));
    }

    /** AC1: a trip the tourist took is past, and can no longer be cancelled. */
    @Test
    void showsMyTakenTripAsPast() throws Exception {
        String bookingId = book(me, inThreeDays, 1);
        payAndConfirm(BOOKINGS + "/" + bookingId);
        setState(bookingId, "COMPLETED");

        dashboard(me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings.active", empty()))
                .andExpect(jsonPath("$.bookings.past", hasSize(1)))
                .andExpect(jsonPath("$.bookings.past[0].id").value(bookingId))
                .andExpect(jsonPath("$.bookings.past[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.bookings.past[0].cancellable").value(false))
                .andExpect(jsonPath("$.bookings.past[0].refundPercentNow").doesNotExist());
    }

    /**
     * AC1: unpaid (in the cart) and cancelled bookings are not listed; the payment and refund of the cancelled one
     * are in the history (AC2).
     */
    @Test
    void leavesOutBookingsIWillNotTakeButKeepsTheirCharges() throws Exception {
        book(me, fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(4)), 10), 1);
        String cancelled = book(me, inThreeDays, 2);
        payAndConfirm(BOOKINGS + "/" + cancelled);
        cancel(me, BOOKINGS + "/" + cancelled).andExpect(status().isOk());

        dashboard(me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings.active", empty()))
                .andExpect(jsonPath("$.bookings.past", empty()))
                .andExpect(jsonPath("$.charges.entries[*].type", contains("REFUND", "PAYMENT")))
                .andExpect(jsonPath("$.charges.entries[0].amount").value(30.00))
                .andExpect(jsonPath("$.charges.entries[0].percent").value(100))
                .andExpect(jsonPath("$.charges.entries[0].refundStatus").value("PENDING"))
                .andExpect(jsonPath("$.charges.entries[1].amount").value(30.00))
                .andExpect(jsonPath("$.charges.totalPaid").value(30.00))
                .andExpect(jsonPath("$.charges.totalRefunded").value(30.00))
                .andExpect(jsonPath("$.charges.totalSpent").value(0.00));
    }

    /** AC3: an empty state, not an error. */
    @Test
    void isEmptyForATouristWithNothing() throws Exception {
        dashboard(me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings.active", empty()))
                .andExpect(jsonPath("$.bookings.past", empty()))
                .andExpect(jsonPath("$.bookings.itineraries", empty()))
                .andExpect(jsonPath("$.charges.entries", empty()))
                .andExpect(jsonPath("$.charges.totalPaid").value(0.00))
                .andExpect(jsonPath("$.charges.totalRefunded").value(0.00))
                .andExpect(jsonPath("$.charges.totalSpent").value(0.00));
    }

    // ----- Payments and charges -----

    /** AC2: a payment started (waiting for Stripe) or declined is not a charge. */
    @Test
    void paymentsThatDidNotGoThroughAreNotCharges() throws Exception {
        String waiting = book(me, inThreeDays, 1);
        pay(me, BOOKINGS + "/" + waiting).andExpect(status().isCreated());
        String declined = book(me, fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(4)), 10), 1);
        String paymentId = JsonPath.read(pay(me, BOOKINGS + "/" + declined).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        payments.paymentFailed(UUID.fromString(paymentId));

        dashboard(me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.charges.entries", empty()))
                .andExpect(jsonPath("$.charges.totalSpent").value(0.00));
    }

    /** AC2 and BR25: an itinerary paid in one step is one payment of its trips; each trip shows its share. */
    @Test
    void anItineraryPaidInOneStepIsOnePayment() throws Exception {
        Trip later = laterThan(inThreeDays);
        String itineraryId = bookItinerary(me, inThreeDays, later);
        String paymentId = payAndConfirm(ITINERARIES + "/" + itineraryId);

        dashboard(me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings.active", hasSize(2)))
                .andExpect(jsonPath("$.bookings.active[*].itineraryId", everyItem(is(itineraryId))))
                .andExpect(jsonPath("$.bookings.active[*].payment.id", everyItem(is(paymentId))))
                .andExpect(jsonPath("$.bookings.active[*].payment.amount", contains(15.0, 15.0)))
                .andExpect(jsonPath("$.bookings.itineraries", hasSize(1)))
                .andExpect(jsonPath("$.bookings.itineraries[0].id").value(itineraryId))
                .andExpect(jsonPath("$.bookings.itineraries[0].status").value("BOOKED"))
                .andExpect(jsonPath("$.bookings.itineraries[0].cancellable").value(true))
                .andExpect(jsonPath("$.charges.entries", hasSize(1)))
                .andExpect(jsonPath("$.charges.entries[0].type").value("PAYMENT"))
                .andExpect(jsonPath("$.charges.entries[0].id").value(paymentId))
                .andExpect(jsonPath("$.charges.entries[0].amount").value(30.00))
                .andExpect(jsonPath("$.charges.entries[0].method").value("CARD"))
                .andExpect(jsonPath("$.charges.entries[0].paymentStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.charges.entries[0].itineraryId").value(itineraryId))
                .andExpect(jsonPath("$.charges.entries[0].tripTitles", hasSize(2)))
                .andExpect(jsonPath("$.charges.totalSpent").value(30.00));
    }

    // ----- Cancelling from the dashboard (AC4) -----

    /**
     * BR16: ten hours ahead, half back. The booking leaves the dashboard, its refund appears in the history and the
     * total spent goes down by it.
     */
    @Test
    void aBookingCancelledFromTheDashboardLeavesItWithItsRefundInTheHistory() throws Exception {
        Trip inTenHours = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(10)), 10);
        String bookingId = book(me, inTenHours, 1);
        payAndConfirm(BOOKINGS + "/" + bookingId);
        dashboard(me)
                .andExpect(jsonPath("$.bookings.active[0].cancellable").value(true))
                .andExpect(jsonPath("$.bookings.active[0].refundPercentNow").value(50));

        cancel(me, BOOKINGS + "/" + bookingId).andExpect(status().isOk());

        dashboard(me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings.active", empty()))
                .andExpect(jsonPath("$.bookings.past", empty()))
                .andExpect(jsonPath("$.charges.entries[0].type").value("REFUND"))
                .andExpect(jsonPath("$.charges.entries[0].amount").value(7.50))
                .andExpect(jsonPath("$.charges.entries[0].percent").value(50))
                .andExpect(jsonPath("$.charges.entries[0].tripTitles", contains(inTenHours.getTitle())))
                .andExpect(jsonPath("$.charges.totalSpent").value(7.50));
    }

    /** One trip of an itinerary cancelled: the other stays, and the itinerary can still be cancelled whole. */
    @Test
    void cancellingOneTripOfAnItineraryKeepsTheOthers() throws Exception {
        String itineraryId = bookItinerary(me, inThreeDays, laterThan(inThreeDays));
        payAndConfirm(ITINERARIES + "/" + itineraryId);
        List<String> trips = bookingsOf(itineraryId);

        cancel(me, BOOKINGS + "/" + trips.getFirst()).andExpect(status().isOk());

        dashboard(me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings.active[*].id", contains(trips.get(1))))
                .andExpect(jsonPath("$.bookings.itineraries[0].cancellable").value(true))
                .andExpect(jsonPath("$.charges.entries[*].type", contains("REFUND", "PAYMENT")))
                .andExpect(jsonPath("$.charges.entries[0].itineraryId").value(itineraryId))
                .andExpect(jsonPath("$.charges.totalSpent").value(15.00));
    }

    @Test
    void aWholeItineraryCancelledFromTheDashboardLeavesIt() throws Exception {
        String itineraryId = bookItinerary(me, inThreeDays, laterThan(inThreeDays));
        payAndConfirm(ITINERARIES + "/" + itineraryId);

        cancel(me, ITINERARIES + "/" + itineraryId).andExpect(status().isOk());

        dashboard(me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings.active", empty()))
                .andExpect(jsonPath("$.bookings.itineraries", empty()))
                .andExpect(jsonPath("$.charges.entries[*].type", contains("REFUND", "REFUND", "PAYMENT")))
                .andExpect(jsonPath("$.charges.totalSpent").value(0.00));
    }

    // ----- Whose dashboard -----

    /** SLO9: never another tourist's bookings, payments or refunds. */
    @Test
    void showsNothingOfAnotherTourist() throws Exception {
        Jwt someoneElse = fixtures.tourist();
        String theirs = book(someoneElse, inThreeDays, 1);
        payAndConfirm(someoneElse, BOOKINGS + "/" + theirs);
        String theirCancelled = book(someoneElse, inThreeDays, 1);
        payAndConfirm(someoneElse, BOOKINGS + "/" + theirCancelled);
        cancel(someoneElse, BOOKINGS + "/" + theirCancelled).andExpect(status().isOk());
        String mine = book(me, inThreeDays, 1);
        payAndConfirm(BOOKINGS + "/" + mine);

        dashboard(me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookings.active[*].id", contains(mine)))
                .andExpect(jsonPath("$.bookings.active[*].id", not(hasItem(theirs))))
                .andExpect(jsonPath("$.charges.entries", hasSize(1)))
                .andExpect(jsonPath("$.charges.totalSpent").value(15.00));
    }

    @Test
    void nobodyLoggedInIsUnauthorized() throws Exception {
        mvc.perform(get(DASHBOARD)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "ADMIN"})
    void onlyTouristsHaveADashboard(String role) throws Exception {
        String sub = UUID.randomUUID().toString();
        Jwt notATourist = KeycloakTokens.accessToken(sub, sub + "@example.test", KeycloakTokens.ADULT_BIRTH_DATE,
                role);

        dashboard(notATourist).andExpect(status().isForbidden());
    }

    // ----- Queries -----

    /**
     * The dashboard is read with a fixed number of queries, however many bookings, payments and refunds the tourist
     * has (no query per booking). Hibernate counts the statements while the test runs; the persistence context is
     * cleared first, so nothing is read from it instead of the database.
     */
    @Test
    void readsTheDashboardWithAFixedNumberOfQueries() throws Exception {
        String one = book(me, inThreeDays, 1);
        payAndConfirm(BOOKINGS + "/" + one);
        long withOneBooking = statementsToRead(me);

        Jwt busy = fixtures.tourist();
        for (int day = 3; day <= 7; day++) {
            Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(day)), 10);
            String booking = book(busy, trip, 1);
            payAndConfirm(busy, BOOKINGS + "/" + booking);
        }
        String cancelled = book(busy, inThreeDays, 1);
        payAndConfirm(busy, BOOKINGS + "/" + cancelled);
        cancel(busy, BOOKINGS + "/" + cancelled).andExpect(status().isOk());
        String itineraryId = bookItinerary(busy, fixtures.trip(VehicleCategory.MOLICEIRO,
                NOW.plus(Duration.ofDays(10)), 10), fixtures.trip(VehicleCategory.MOLICEIRO,
                NOW.plus(Duration.ofDays(10)).plus(Duration.ofHours(2)), 10));
        payAndConfirm(busy, ITINERARIES + "/" + itineraryId);

        assertThat(statementsToRead(busy)).as("statements with 8 bookings").isEqualTo(withOneBooking);
    }

    // ----- Helpers -----

    private ResultActions dashboard(Jwt user) throws Exception {
        return mvc.perform(as(user, get(DASHBOARD)));
    }

    /** The SQL statements that reading the user's dashboard sends. */
    private long statementsToRead(Jwt user) throws Exception {
        em.flush();
        em.clear();
        Statistics statistics = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        statistics.setStatisticsEnabled(true);
        try {
            dashboard(user).andExpect(status().isOk());
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private ResultActions cancel(Jwt user, String resource) throws Exception {
        return mvc.perform(as(user, post(resource + "/cancellation")));
    }

    private ResultActions pay(Jwt user, String resource) throws Exception {
        return mvc.perform(as(user, post(resource + "/payments").contentType(MediaType.APPLICATION_JSON)
                .content(CARD)));
    }

    private String payAndConfirm(String resource) throws Exception {
        return payAndConfirm(me, resource);
    }

    /** Pays the booking or itinerary: the payment is started, then Stripe reports it succeeded. */
    private String payAndConfirm(Jwt user, String resource) throws Exception {
        String body = pay(user, resource).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString();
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
    private Trip laterThan(Trip trip) {
        return fixtures.trip("Later trip", VehicleCategory.MOLICEIRO,
                trip.getScheduledStart().plus(Duration.ofHours(2)), 10);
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

    /** For a state the tourist cannot reach through the API (the operator ends the trip, SCRUM-57). */
    private void setState(String bookingId, String state) {
        em.flush();
        jdbc.update("""
                update booking set status_id = (select id from booking_status where status = ?) where id = ?
                """, state, UUID.fromString(bookingId));
        em.clear();
    }

    /** The request carries this user's access token, which the mocked decoder accepts. */
    private MockHttpServletRequestBuilder as(Jwt token, MockHttpServletRequestBuilder request) {
        when(jwtDecoder.decode(token.getTokenValue())).thenReturn(token);
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token.getTokenValue());
    }
}
