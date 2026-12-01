package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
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

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.ApiTestConfiguration;

/**
 * REST API of vehicle problem reports (SCRUM-65): {@code POST /api/v1/bookings/{id}/problem-reports} (tourist) and
 * {@code GET /api/v1/problem-reports} + {@code PUT /api/v1/problem-reports/{id}/read} (operator).
 */
@ApiIntegrationTest
@Transactional
class ProblemReportControllerIT {

    private static final Instant NOW = ApiTestConfiguration.NOW;
    private static final String REPORTS = "/api/v1/problem-reports";
    private static final String BOOKING_CODE = "BK-TEST-1";
    private static final String DESCRIPTION = "The left door does not close";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private UserRepository users;

    @Autowired
    private TouristRepository tourists;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private BookingStatusRepository bookingStatuses;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager em;

    private Jwt me;
    private Trip trip;
    private Booking booking;

    @BeforeEach
    void setUp() {
        me = fixtures.tourist();
        trip = fixtures.trip("Ria at dawn", VehicleCategory.MOLICEIRO, NOW.minusSeconds(7200), 10);
        trip.getVehicle().setStatus(vehicleStatuses.findByStatus(VehicleState.AVAILABLE).orElseThrow());
        vehicles.save(trip.getVehicle());
        booking = bookingOf(me, BookingState.COMPLETED);
    }

    @Test
    void touristReportsProblemWithoutTouchingVehicleAndOperatorReadsAndMarksRead() throws Exception {
        String firstId = reported(DESCRIPTION);
        String secondId = reported("Broken seat");
        em.flush();
        jdbc.update("update problem_report set created_at = created_at - interval '1 minute' where id = ?",
            UUID.fromString(firstId));
        em.clear();

        // No ticket opened; vehicle stays AVAILABLE
        assertThat(jdbc.queryForObject("select count(*) from maintenance_ticket where vehicle_id = ?", Integer.class,
            trip.getVehicle().getId())).isZero();

        // Operator of the vehicle's company sees newest first with no tourist identity fields
        Jwt operator = fixtures.operatorOf(trip.getCompany());
        Jwt colleague = fixtures.operatorOf(trip.getCompany());
        String listed = mvc.perform(fixtures.as(operator, get(REPORTS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(2)))
            .andExpect(jsonPath("$[*].id", contains(secondId, firstId)))
            .andExpect(jsonPath("$[0]", aMapWithSize(9)))
            .andExpect(jsonPath("$[0].bookingCode").value(BOOKING_CODE))
            .andExpect(jsonPath("$[0].read").value(false))
            .andReturn().getResponse().getContentAsString();
        assertThat(listed).doesNotContain(me.getSubject(), booking.getTourist().getUserId().toString());

        // Marking as read is idempotent and per-operator
        mvc.perform(fixtures.as(operator, put(REPORTS + "/" + secondId + "/read"))).andExpect(status().isNoContent());
        mvc.perform(fixtures.as(operator, put(REPORTS + "/" + secondId + "/read"))).andExpect(status().isNoContent());
        mvc.perform(fixtures.as(operator, get(REPORTS))).andExpect(jsonPath("$[0].read").value(true));
        mvc.perform(fixtures.as(colleague, get(REPORTS))).andExpect(jsonPath("$[0].read").value(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"description\": null}", "{\"description\": \"   \"}"})
    void refusesMissingOrBlankDescription(String body) throws Exception {
        send(me, booking.getId(), body)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.description").isNotEmpty());
        assertThat(savedReports()).isZero();
    }

    @Test
    void enforcesDescriptionLengthAndBusinessRules() throws Exception {
        report(me, "x".repeat(2001))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.description").isNotEmpty());
        report(me, "x".repeat(2000)).andExpect(status().isCreated());

        // Non-completed booking -> 422
        Booking pending = bookingOf(me, BookingState.CONFIRMED);
        send(me, pending.getId(), body(DESCRIPTION)).andExpect(status().isUnprocessableContent());

        // Trip without vehicle -> 422
        em.flush();
        jdbc.update("update trip set vehicle_id = null where id = ?", trip.getId());
        em.clear();
        report(me, DESCRIPTION).andExpect(status().isUnprocessableContent());
    }

    @Test
    void enforcesOwnershipCrossCompanyIsolationAndRoles() throws Exception {
        String reportId = reported(DESCRIPTION);

        // Tourist ownership & unknown booking
        report(fixtures.tourist(), DESCRIPTION)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.detail", containsString("booking")));
        send(me, UUID.randomUUID(), body(DESCRIPTION)).andExpect(status().isNotFound());

        // Operator scoping & unknown report
        Trip theirs = fixtures.trip(VehicleCategory.KART, NOW.plusSeconds(86400), 2);
        Jwt otherOperator = fixtures.operatorOf(theirs.getCompany());
        mvc.perform(fixtures.as(otherOperator, get(REPORTS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", empty()));
        mvc.perform(fixtures.as(otherOperator, put(REPORTS + "/" + reportId + "/read")))
            .andExpect(status().isForbidden());
        mvc.perform(fixtures.as(fixtures.operatorWithoutCompany(), get(REPORTS))).andExpect(status().isForbidden());
        mvc.perform(fixtures.as(fixtures.operatorOf(trip.getCompany()),
            put(REPORTS + "/" + UUID.randomUUID() + "/read"))).andExpect(status().isNotFound());

        // Role boundaries & unauthenticated requests
        report(fixtures.operatorOf(trip.getCompany()), DESCRIPTION).andExpect(status().isForbidden());
        mvc.perform(fixtures.as(me, get(REPORTS))).andExpect(status().isForbidden());
        mvc.perform(fixtures.as(me, put(REPORTS + "/" + reportId + "/read"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/bookings/" + booking.getId() + "/problem-reports")
            .contentType(MediaType.APPLICATION_JSON).content(body(DESCRIPTION))).andExpect(status().isUnauthorized());
        mvc.perform(get(REPORTS)).andExpect(status().isUnauthorized());
        mvc.perform(put(REPORTS + "/" + reportId + "/read")).andExpect(status().isUnauthorized());
    }

    private ResultActions report(Jwt user, String description) throws Exception {
        return send(user, booking.getId(), body(description));
    }

    private String reported(String description) throws Exception {
        String answer = report(me, description).andExpect(status().isCreated()).andReturn().getResponse()
            .getContentAsString();
        return JsonPath.read(answer, "$.id");
    }

    private ResultActions send(Jwt user, UUID bookingId, String body) throws Exception {
        return mvc.perform(fixtures.as(user, post("/api/v1/bookings/" + bookingId + "/problem-reports")
            .contentType(MediaType.APPLICATION_JSON).content(body)));
    }

    private static String body(String description) {
        return "{\"description\": \"" + description + "\"}";
    }

    private int savedReports() {
        em.flush();
        return jdbc.queryForObject("select count(*) from problem_report where booking_id = ?", Integer.class,
            booking.getId());
    }

    private Booking bookingOf(Jwt tourist, BookingState state) {
        User user = users.findByExternalId(tourist.getSubject()).orElseThrow();
        Booking created = new Booking();
        created.setTourist(tourists.findById(user.getId()).orElseThrow());
        created.setTrip(trip);
        created.setSeats(1);
        created.setPrice(ApiFixtures.PRICE);
        created.setCode(BOOKING_CODE);
        created.setCreatedAt(NOW);
        created.setStatus(bookingStatuses.findByStatus(state).orElseThrow());
        return bookings.save(created);
    }
}
