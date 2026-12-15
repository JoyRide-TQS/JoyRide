package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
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

/**
 * REST API of the tourist dashboard (SCRUM-68): {@code GET /api/v1/dashboard}. Rules are unit-tested in
 * {@code DashboardRulesTest}, {@code ChargeHistoryTest} and {@code DashboardServiceTest}; here we verify database
 * aggregation, query count (no N+1), isolation and security.
 */
@ApiIntegrationTest
@Transactional
class DashboardControllerIT {

    private static final Instant NOW = ApiTestConfiguration.NOW;
    private static final String DASHBOARD = "/api/v1/dashboard";
    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String ITINERARIES = "/api/v1/itineraries";
    private static final String CARD = "{\"method\": \"CARD\"}";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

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
    void returnsEmptyDashboardWhenTouristHasNothing() throws Exception {
        dashboard(me)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.bookings.active", empty()))
            .andExpect(jsonPath("$.bookings.past", empty()))
            .andExpect(jsonPath("$.bookings.itineraries", empty()))
            .andExpect(jsonPath("$.charges.entries", empty()))
            .andExpect(jsonPath("$.charges.totalSpent").value(0.00));
    }

    @Test
    void showsActivePastItineraryAndChargeHistoryExcludingUnconfirmedPayments() throws Exception {
        // Active booking
        String activeId = book(me, inThreeDays, 2);
        payAndConfirm(me, BOOKINGS + "/" + activeId);

        // Past (completed) booking
        String pastId = book(me, inThreeDays, 1);
        payAndConfirm(me, BOOKINGS + "/" + pastId);
        setState(pastId, "COMPLETED");

        // Paid itinerary (one payment, two bookings)
        Trip later = laterThan(inThreeDays);
        String itineraryId = bookItinerary(me, inThreeDays, later);
        String itinPayment = payAndConfirm(me, ITINERARIES + "/" + itineraryId);

        // Unpaid booking in cart and failed payment must not appear as active or charges
        String unpaid = book(me, fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(4)), 10), 1);
        String failedPayment = JsonPath.read(pay(me, BOOKINGS + "/" + unpaid).andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");
        payments.paymentFailed(UUID.fromString(failedPayment));

        // Cancelled booking disappears from active but keeps payment + refund in charges
        String cancelled = book(me, fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(10)), 10), 1);
        payAndConfirm(me, BOOKINGS + "/" + cancelled);
        cancel(me, BOOKINGS + "/" + cancelled).andExpect(status().isOk());

        dashboard(me)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.bookings.active", hasSize(3)))
            .andExpect(jsonPath("$.bookings.past[*].id", contains(pastId)))
            .andExpect(jsonPath("$.bookings.past[0].cancellable").value(false))
            .andExpect(jsonPath("$.bookings.active[0].progress.state").value("SCHEDULED"))
            .andExpect(jsonPath("$.bookings.active[0].progress.actualStart").doesNotExist())
            .andExpect(jsonPath("$.bookings.active[0].progress.vehicle").doesNotExist())
            .andExpect(jsonPath("$.bookings.itineraries[*].id", contains(itineraryId)))
            .andExpect(jsonPath("$.bookings.active[?(@.itineraryId == '%s')].payment.id", itineraryId)
                .value(everyItem(is(itinPayment))))
            .andExpect(jsonPath("$.charges.entries[0].type").value("REFUND"))
            .andExpect(jsonPath("$.charges.entries[0].amount").value(7.50))
            .andExpect(jsonPath("$.charges.totalPaid").value(90.00))
            .andExpect(jsonPath("$.charges.totalRefunded").value(7.50))
            .andExpect(jsonPath("$.charges.totalSpent").value(82.50));
    }

    @Test
    void isolatesAnotherTouristsDataAndRequiresTouristRole() throws Exception {
        Jwt other = fixtures.tourist();
        String theirs = book(other, inThreeDays, 1);
        payAndConfirm(other, BOOKINGS + "/" + theirs);
        String mine = book(me, inThreeDays, 1);
        payAndConfirm(me, BOOKINGS + "/" + mine);

        dashboard(me)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.bookings.active[*].id", contains(mine)))
            .andExpect(jsonPath("$.bookings.active[*].id", not(hasItem(theirs))))
            .andExpect(jsonPath("$.charges.totalSpent").value(15.00));

        mvc.perform(get(DASHBOARD)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "ADMIN"})
    void onlyTouristsHaveADashboard(String role) throws Exception {
        dashboard(fixtures.tokenFor(UUID.randomUUID().toString(), role)).andExpect(status().isForbidden());
    }

    /** Fixed number of SQL statements regardless of how many bookings/payments/refunds exist (no N+1). */
    @Test
    void readsTheDashboardWithAFixedNumberOfQueries() throws Exception {
        String one = book(me, inThreeDays, 1);
        payAndConfirm(me, BOOKINGS + "/" + one);
        long withOneBooking = statementsToRead(me);

        Jwt busy = fixtures.tourist();
        for (int day = 3; day <= 7; day++) {
            Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(day)), 10);
            payAndConfirm(busy, BOOKINGS + "/" + book(busy, trip, 1));
        }
        String cancelled = book(busy, inThreeDays, 1);
        payAndConfirm(busy, BOOKINGS + "/" + cancelled);
        cancel(busy, BOOKINGS + "/" + cancelled).andExpect(status().isOk());
        String itineraryId = bookItinerary(busy,
            fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(10)), 10),
            fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofDays(10)).plus(Duration.ofHours(2)), 10));
        payAndConfirm(busy, ITINERARIES + "/" + itineraryId);

        assertThat(statementsToRead(busy)).as("statements with 8 bookings").isEqualTo(withOneBooking);
    }

    private ResultActions dashboard(Jwt user) throws Exception {
        return mvc.perform(fixtures.as(user, get(DASHBOARD)));
    }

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
        return mvc.perform(fixtures.as(user, post(resource + "/cancellation")));
    }

    private ResultActions pay(Jwt user, String resource) throws Exception {
        return mvc.perform(fixtures.as(user, post(resource + "/payments")
            .contentType(MediaType.APPLICATION_JSON).content(CARD)));
    }

    private String payAndConfirm(Jwt user, String resource) throws Exception {
        String body = pay(user, resource).andExpect(status().isCreated()).andReturn().getResponse()
            .getContentAsString();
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

    private Trip laterThan(Trip trip) {
        return fixtures.trip("Later trip", VehicleCategory.MOLICEIRO,
            trip.getScheduledStart().plus(Duration.ofHours(2)), 10);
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

    private void setState(String bookingId, String state) {
        em.flush();
        jdbc.update("""
                update booking set status_id = (select id from booking_status where status = ?) where id = ?
                """, state, UUID.fromString(bookingId));
        em.clear();
    }
}
