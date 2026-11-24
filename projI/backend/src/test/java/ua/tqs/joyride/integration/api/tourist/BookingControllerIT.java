package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.support.KeycloakTokens;

/**
 * REST API of bookings (SCRUM-59): {@code POST /api/v1/bookings}, {@code GET} and {@code PATCH /api/v1/bookings/{id}},
 * for tourists. The whole chain runs (security with Keycloak-shaped tokens, controller, service, PostgreSQL); only the
 * token signature check is mocked and "now" is fixed. The rules themselves are unit tested (BookingServiceTest); here
 * each kind of answer is checked once. Each test is rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class BookingControllerIT {

    static final String BOOKINGS = "/api/v1/bookings";
    private static final String PROBLEM_JSON = "application/problem+json";

    static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {

        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE);
        }
    }

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private BookingFixtures fixtures;

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private BookingStatusRepository statuses;

    private Jwt me;
    private Trip trip;

    @BeforeEach
    void setUp() {
        me = fixtures.tourist();
        trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(2)), 10);
    }

    // ----- Book seats -----

    /** AC1: an unpaid booking, priced per seat, with 15 minutes to pay; its address is in the Location header. */
    @Test
    void booksSeats() throws Exception {
        String id = bookingId(book(me, trip, 2)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.tripId").value(trip.getId().toString()))
            .andExpect(jsonPath("$.seats").value(2))
            .andExpect(jsonPath("$.price").value(30.00))
            .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
            .andExpect(jsonPath("$.expiresAt").value("2026-12-01T09:15:00Z")));

        mvc.perform(as(me, get(BOOKINGS + "/" + id)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.seats").value(2));
        assertThat(bookings.findById(UUID.fromString(id))).hasValueSatisfying(booking -> {
            assertThat(booking.getTourist().getUser().getExternalId()).isEqualTo(me.getSubject());
            assertThat(booking.getCode()).isNull();
            assertThat(booking.getCreatedAt()).isEqualTo(NOW);
        });
    }

    /** AC2: fewer than one seat is an invalid request that names the field. */
    @Test
    void refusesFewerThanOneSeat() throws Exception {
        book(me, trip, 0)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.errors.seats").exists());
    }

    @Test
    void unknownTripIsNotFound() throws Exception {
        mvc.perform(as(me, post(BOOKINGS).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\": \"" + UUID.randomUUID() + "\", \"seats\": 1}")))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    /** SCRUM-54 AC9: a trip without a driver is not offered to tourists, not even by its id. */
    @Test
    void tripWithoutADriverIsNotFound() throws Exception {
        fixtures.removeDriver(trip);

        book(me, trip, 1)
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    /** A broken business rule (here BR11) is a 422 whose detail gives the reason. */
    @Test
    void brokenRuleIsUnprocessableWithItsReason() throws Exception {
        Trip small = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(2)), 3);

        book(me, small, 4)
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail").value("Only 3 seats left on this trip."));
    }

    // ----- My booking -----

    /** The API does not reveal that another tourist's booking exists. */
    @Test
    void anotherTouristsBookingIsNotFound() throws Exception {
        String id = bookingId(book(me, trip, 2));

        mvc.perform(as(fixtures.tourist(), get(BOOKINGS + "/" + id)))
            .andExpect(status().isNotFound());
        mvc.perform(as(fixtures.tourist(), patch(BOOKINGS + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"seats\": 3}")))
            .andExpect(status().isNotFound());
    }

    // ----- Add seats -----

    /** AC7: the price follows the new number of seats; the time to pay does not change. */
    @Test
    void addsSeatsToMyUnpaidBooking() throws Exception {
        String id = bookingId(book(me, trip, 2));

        mvc.perform(as(me, patch(BOOKINGS + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"seats\": 3}")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.seats").value(3))
            .andExpect(jsonPath("$.price").value(45.00))
            .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
            .andExpect(jsonPath("$.expiresAt").value("2026-12-01T09:15:00Z"));
    }

    @Test
    void paidBookingCannotGetMoreSeats() throws Exception {
        String id = bookingId(book(me, trip, 2));
        bookings.findById(UUID.fromString(id)).orElseThrow()
                .setStatus(statuses.findByStatus(BookingState.CONFIRMED).orElseThrow());

        mvc.perform(as(me, patch(BOOKINGS + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"seats\": 3}")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("cancel")));
    }

    // ----- Who can book -----

    /** Without a token, a booking cannot be read; a change is refused even earlier (CSRF, see SecurityIT). */
    @Test
    void requiresLoggingIn() throws Exception {
        mvc.perform(get(BOOKINGS + "/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
    }

    @Test
    void isOnlyForTourists() throws Exception {
        String sub = UUID.randomUUID().toString();
        Jwt operator = KeycloakTokens.accessToken(sub, sub + "@example.test", KeycloakTokens.ADULT_BIRTH_DATE,
                "OPERATOR");

        book(operator, trip, 1).andExpect(status().isForbidden());
    }

    // ----- Helpers -----

    private ResultActions book(Jwt tourist, Trip trip, int seats)
            throws Exception {
        return mvc.perform(as(tourist, post(BOOKINGS).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\": \"" + trip.getId() + "\", \"seats\": " + seats + "}")));
    }

    /** The id of the booking just created, checked against its Location header. */
    private static String bookingId(ResultActions booked) throws Exception {
        MvcResult result = booked.andExpect(status().isCreated()).andReturn();
        String id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(BOOKINGS + "/" + id);
        return id;
    }

    /** The request carries this user's access token, which the mocked decoder accepts. */
    private MockHttpServletRequestBuilder as(Jwt token, MockHttpServletRequestBuilder request) {
        when(jwtDecoder.decode(token.getTokenValue())).thenReturn(token);
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token.getTokenValue());
    }
}
