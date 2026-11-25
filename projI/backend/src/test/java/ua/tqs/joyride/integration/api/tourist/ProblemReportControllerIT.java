package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.support.KeycloakTokens;

/**
 * REST API of the problems reported with vehicles (SCRUM-65): {@code POST /api/v1/bookings/{id}/problem-reports} (the
 * tourist) and {@code GET /api/v1/problem-reports} (the operators of the vehicle's company). The whole chain runs
 * (security with Keycloak-shaped tokens, controller, service, PostgreSQL); only the token signature check is mocked
 * and "now" is fixed. Each test is rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class ProblemReportControllerIT {

    private static final Instant NOW = BookingControllerIT.NOW;
    private static final String REPORTS = "/api/v1/problem-reports";
    private static final String BOOKING_CODE = "BK-TEST-1";
    private static final String DESCRIPTION = "The left door does not close";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private BookingFixtures fixtures;

    @Autowired
    private UserRepository users;

    @Autowired
    private TouristRepository tourists;

    @Autowired
    private OperatorRepository operators;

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

    // ----- Reporting (tourist) -----

    /** AC1. */
    @Test
    void reportsAProblemWithTheVehicleOfMyBooking() throws Exception {
        report(me, DESCRIPTION)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.bookingId").value(booking.getId().toString()))
                .andExpect(jsonPath("$.vehicleId").value(trip.getVehicle().getId().toString()))
                .andExpect(jsonPath("$.description").value(DESCRIPTION))
                .andExpect(jsonPath("$.createdAt").value(NOW.toString()));

        assertThat(savedReports()).isEqualTo(1);
    }

    /** The operator decides what to do with it. */
    @Test
    void opensNoTicketAndLeavesTheVehicleAsItWas() throws Exception {
        report(me, DESCRIPTION).andExpect(status().isCreated());
        em.flush();

        assertThat(jdbc.queryForObject("select count(*) from maintenance_ticket where vehicle_id = ?", Integer.class,
                trip.getVehicle().getId())).isZero();
        assertThat(jdbc.queryForObject("""
                select s.status from vehicle v join vehicle_status s on s.id = v.status_id where v.id = ?
                """, String.class, trip.getVehicle().getId())).isEqualTo("AVAILABLE");
    }

    @Test
    void theSameBookingCanBeReportedAgain() throws Exception {
        report(me, "Flat tyre").andExpect(status().isCreated());
        report(me, "Broken seat").andExpect(status().isCreated());

        assertThat(savedReports()).isEqualTo(2);
    }

    @Test
    void aDescriptionMayHave2000Characters() throws Exception {
        report(me, "x".repeat(2000)).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"description\": null}", "{\"description\": \"\"}", "{\"description\": \"   \"}"})
    void aReportNeedsADescription(String body) throws Exception {
        send(me, booking.getId(), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.description").isNotEmpty());
        assertThat(savedReports()).isZero();
    }

    @Test
    void aDescriptionOver2000CharactersIsRefused() throws Exception {
        report(me, "x".repeat(2001))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.description").isNotEmpty());
        assertThat(savedReports()).isZero();
    }

    @ParameterizedTest
    @EnumSource(value = BookingState.class, mode = EnumSource.Mode.EXCLUDE, names = "COMPLETED")
    void aBookingThatIsNotCompletedIsRefused(BookingState state) throws Exception {
        booking = bookingOf(me, state);

        report(me, DESCRIPTION)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail").isNotEmpty());
        assertThat(savedReports()).isZero();
    }

    @Test
    void aTripWithoutAVehicleIsRefused() throws Exception {
        // In the database only: the fixtures keep the trip object for the other tests
        em.flush();
        jdbc.update("update trip set vehicle_id = null where id = ?", trip.getId());
        em.clear();

        report(me, DESCRIPTION).andExpect(status().is(422));
        assertThat(savedReports()).isZero();
    }

    /** AC2. */
    @Test
    void aBookingOfAnotherTouristIsForbidden() throws Exception {
        report(fixtures.tourist(), DESCRIPTION)
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString("booking")));
        assertThat(savedReports()).isZero();
    }

    @Test
    void anUnknownBookingIsNotFound() throws Exception {
        UUID unknown = UUID.randomUUID();

        send(me, unknown, body(DESCRIPTION))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value(containsString(unknown.toString())));
    }

    @Test
    void anOperatorCannotReport() throws Exception {
        report(operatorOf(trip.getCompany()), DESCRIPTION).andExpect(status().isForbidden());
        assertThat(savedReports()).isZero();
    }

    @Test
    void reportingNeedsALogin() throws Exception {
        mvc.perform(post("/api/v1/bookings/" + booking.getId() + "/problem-reports")
                        .contentType(MediaType.APPLICATION_JSON).content(body(DESCRIPTION)))
                .andExpect(status().isUnauthorized());
    }

    // ----- Reading (operator) -----

    /** AC1: with the vehicle, and only these fields: nothing about the tourist. */
    @Test
    void theOperatorOfTheVehiclesCompanySeesTheReport() throws Exception {
        String id = reported(DESCRIPTION);
        // Logs in for the first time after the report
        Jwt operator = operatorOf(trip.getCompany());

        ResultActions listed = list(operator)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0]", aMapWithSize(9)))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].vehicleId").value(trip.getVehicle().getId().toString()))
                .andExpect(jsonPath("$[0].vehicleCode").value(trip.getVehicle().getCode()))
                .andExpect(jsonPath("$[0].bookingCode").value(BOOKING_CODE))
                .andExpect(jsonPath("$[0].tripId").value(trip.getId().toString()))
                .andExpect(jsonPath("$[0].tripTitle").value("Ria at dawn"))
                .andExpect(jsonPath("$[0].description").value(DESCRIPTION))
                .andExpect(jsonPath("$[0].createdAt").value(NOW.toString()))
                .andExpect(jsonPath("$[0].read").value(false));

        assertThat(listed.andReturn().getResponse().getContentAsString())
                .doesNotContain(me.getSubject(), booking.getTourist().getUserId().toString());
    }

    @Test
    void theNewestReportComesFirst() throws Exception {
        String older = reported("Flat tyre");
        String newer = reported("Broken seat");
        em.flush();
        jdbc.update("update problem_report set created_at = created_at - interval '1 minute' where id = ?",
                UUID.fromString(older));
        em.clear();

        list(operatorOf(trip.getCompany())).andExpect(jsonPath("$[*].id", contains(newer, older)));
    }

    /** BR3. */
    @Test
    void anotherCompanysOperatorDoesNotSeeIt() throws Exception {
        reported(DESCRIPTION);
        Trip theirs = fixtures.trip(VehicleCategory.KART, NOW.plusSeconds(86400), 2);

        list(operatorOf(theirs.getCompany()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", empty()));
    }

    @Test
    void anOperatorWithoutACompanyIsForbidden() throws Exception {
        list(operatorOf(null)).andExpect(status().isForbidden());
    }

    @Test
    void aTouristCannotListReports() throws Exception {
        list(me).andExpect(status().isForbidden());
    }

    @Test
    void listingNeedsALogin() throws Exception {
        mvc.perform(get(REPORTS)).andExpect(status().isUnauthorized());
    }

    /** Each operator has their own reports left to read; marking one twice is fine. */
    @Test
    void anOperatorMarksAReportAsReadForThemselvesOnly() throws Exception {
        String id = reported(DESCRIPTION);
        Jwt operator = operatorOf(trip.getCompany());
        Jwt colleague = operatorOf(trip.getCompany());

        markRead(operator, id).andExpect(status().isNoContent());
        markRead(operator, id).andExpect(status().isNoContent());

        list(operator).andExpect(jsonPath("$[0].read").value(true));
        list(colleague).andExpect(jsonPath("$[0].read").value(false));
    }

    /** BR3. */
    @Test
    void anotherCompanysOperatorCannotMarkItAsRead() throws Exception {
        String id = reported(DESCRIPTION);
        Trip theirs = fixtures.trip(VehicleCategory.KART, NOW.plusSeconds(86400), 2);

        markRead(operatorOf(theirs.getCompany()), id).andExpect(status().isForbidden());
    }

    @Test
    void anUnknownReportCannotBeMarkedAsRead() throws Exception {
        markRead(operatorOf(trip.getCompany()), UUID.randomUUID().toString()).andExpect(status().isNotFound());
    }

    @Test
    void aTouristCannotMarkAReportAsRead() throws Exception {
        markRead(me, reported(DESCRIPTION)).andExpect(status().isForbidden());
    }

    @Test
    void markingAsReadNeedsALogin() throws Exception {
        mvc.perform(put(REPORTS + "/" + UUID.randomUUID() + "/read")).andExpect(status().isUnauthorized());
    }

    // ----- Helpers -----

    private ResultActions markRead(Jwt user, String reportId) throws Exception {
        return mvc.perform(as(user, put(REPORTS + "/" + reportId + "/read")));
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
        return mvc.perform(as(user, post("/api/v1/bookings/" + bookingId + "/problem-reports")
                .contentType(MediaType.APPLICATION_JSON).content(body)));
    }

    private ResultActions list(Jwt user) throws Exception {
        return mvc.perform(as(user, get(REPORTS)));
    }

    private static String body(String description) {
        return "{\"description\": \"" + description + "\"}";
    }

    /** The reports of the test's booking. */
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
        created.setPrice(BookingFixtures.PRICE);
        created.setCode(BOOKING_CODE);
        created.setCreatedAt(NOW);
        created.setStatus(bookingStatuses.findByStatus(state).orElseThrow());
        return bookings.save(created);
    }

    /** An operator of this company (none yet if null), with the access token Keycloak would issue them. */
    private Jwt operatorOf(Company company) {
        User user = users.save(TestData.user());
        Operator operator = new Operator();
        operator.setUser(user);
        operator.setCompany(company);
        operators.save(operator);
        return KeycloakTokens.accessToken(user.getExternalId(), user.getExternalId() + "@example.test",
                KeycloakTokens.ADULT_BIRTH_DATE, "OPERATOR");
    }

    /** The request carries this user's access token, which the mocked decoder accepts. */
    private MockHttpServletRequestBuilder as(Jwt token, MockHttpServletRequestBuilder request) {
        when(jwtDecoder.decode(token.getTokenValue())).thenReturn(token);
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token.getTokenValue());
    }
}
