package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.support.KeycloakTokens;

/**
 * REST API of itineraries (SCRUM-60), for tourists: the draft ({@code /api/v1/itineraries/draft}), its trips and its
 * booking, and booked itineraries. The whole chain runs (security with Keycloak-shaped tokens, controller, service,
 * PostgreSQL); only the token signature check is mocked and "now" is fixed. The rules themselves are unit tested
 * (ItineraryRulesTest, ItineraryServiceTest); here each kind of answer is checked once. Each test is rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class ItineraryControllerIT {

    static final String ITINERARIES = "/api/v1/itineraries";
    static final String DRAFT = ITINERARIES + "/draft";
    private static final String PROBLEM_JSON = "application/problem+json";

    private static final Instant TOMORROW_NINE = BookingControllerIT.NOW.plus(Duration.ofDays(1));

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private BookingFixtures fixtures;

    @Autowired
    private JdbcTemplate jdbc;

    private Jwt me;
    private Trip canal;
    private Trip tuktuk;

    @BeforeEach
    void setUp() {
        me = fixtures.tourist();
        canal = fixtures.trip("Morning canal", VehicleCategory.MOLICEIRO, TOMORROW_NINE, 10);
        tuktuk = fixtures.trip("Old town tuktuk", VehicleCategory.TUKTUK, TOMORROW_NINE.plus(Duration.ofHours(2)), 10);
    }

    // ----- The draft -----

    @Test
    void startsADraft() throws Exception {
        String id = JsonPath.read(start(me, 2)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.seats").value(2))
                .andExpect(jsonPath("$.trips").isEmpty())
                .andExpect(jsonPath("$.bookable").value(false))
                .andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(as(me, get(DRAFT)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(id));
        mvc.perform(as(me, get(ITINERARIES + "/" + id))).andExpect(status().isOk());
    }

    @Test
    void refusesFewerThanOneSeat() throws Exception {
        start(me, 0)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.errors.seats").exists());
    }

    /** AC11. */
    @Test
    void aSecondDraftIsUnprocessable() throws Exception {
        start(me, 2).andExpect(status().isCreated());

        start(me, 3)
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail", containsString("already building")));
    }

    @Test
    void noDraftIsNotFound() throws Exception {
        mvc.perform(as(me, get(DRAFT)))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    }

    // ----- Its trips -----

    /** AC1: chronological, with the total for the group and each trip's availability. */
    @Test
    void addsTrips() throws Exception {
        start(me, 2);
        addTrip(me, tuktuk).andExpect(status().isOk());

        addTrip(me, canal)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.trips[0].title").value("Morning canal"))
            .andExpect(jsonPath("$.trips[0].vehicleType").value("MOLICEIRO"))
            .andExpect(jsonPath("$.trips[0].seatsLeft").value(10))
            .andExpect(jsonPath("$.trips[0].availability").value("AVAILABLE"))
            .andExpect(jsonPath("$.trips[0].unavailableReason").doesNotExist())
            .andExpect(jsonPath("$.trips[1].title").value("Old town tuktuk"))
            .andExpect(jsonPath("$.totalPrice").value(60.00))
            .andExpect(jsonPath("$.bookable").value(true));
    }

    @Test
    void unknownTripIsNotFound() throws Exception {
        start(me, 2);

        mvc.perform(as(me, post(DRAFT + "/trips").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\": \"" + UUID.randomUUID() + "\"}")))
            .andExpect(status().isNotFound());
        mvc.perform(as(me, post(DRAFT + "/trips").contentType(MediaType.APPLICATION_JSON).content("{}")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.tripId").exists());
    }

    /** SCRUM-54 AC9: a trip without a driver is not offered to tourists, not even by its id. */
    @Test
    void tripWithoutADriverIsNotFound() throws Exception {
        start(me, 2);
        fixtures.removeDriver(tuktuk);

        addTrip(me, tuktuk).andExpect(status().isNotFound());
    }

    /** A broken rule (here BR13) is a 422 whose detail gives the reason. */
    @Test
    void brokenRuleIsUnprocessableWithItsReason() throws Exception {
        Trip overlapping = fixtures.trip("Overlapping", VehicleCategory.MOLICEIRO,
                canal.getScheduledEnd().minusSeconds(1), 10);
        start(me, 2);
        addTrip(me, canal);

        addTrip(me, overlapping)
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.detail", containsString("overlaps \"Morning canal\"")));
    }

    /** AC9, AC10. */
    @Test
    void changesTheDraft() throws Exception {
        Trip lateCanal = fixtures.trip("Late canal", VehicleCategory.MOLICEIRO,
                TOMORROW_NINE.plus(Duration.ofMinutes(30)), 10);
        start(me, 2);
        addTrip(me, canal);
        addTrip(me, tuktuk);

        mvc.perform(as(me, put(DRAFT + "/trips/" + canal.getId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\": \"" + lateCanal.getId() + "\"}")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.trips[0].title").value("Late canal"));
        mvc.perform(as(me, delete(DRAFT + "/trips/" + tuktuk.getId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.trips.length()").value(1));
        mvc.perform(as(me, patch(DRAFT).contentType(MediaType.APPLICATION_JSON).content("{\"seats\": 3}")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.seats").value(3))
            .andExpect(jsonPath("$.totalPrice").value(45.00));
        mvc.perform(as(me, delete(DRAFT + "/trips/" + canal.getId())))
            .andExpect(status().isNotFound());
    }

    @Test
    void discardsTheDraft() throws Exception {
        start(me, 2);
        addTrip(me, canal);

        mvc.perform(as(me, delete(DRAFT))).andExpect(status().isNoContent());

        mvc.perform(as(me, get(DRAFT))).andExpect(status().isNotFound());
    }

    // ----- Booking it -----

    /** AC6: one unpaid booking per trip, made with the itinerary; the booked itinerary is at the Location. */
    @Test
    void booksTheDraft() throws Exception {
        start(me, 2);
        addTrip(me, canal);
        addTrip(me, tuktuk);

        String id = JsonPath.read(mvc.perform(as(me, post(DRAFT + "/bookings")))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString(ITINERARIES + "/")))
                .andExpect(jsonPath("$.status").value("BOOKED"))
                .andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(as(me, get(ITINERARIES + "/" + id)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("BOOKED"));
        mvc.perform(as(me, get(DRAFT))).andExpect(status().isNotFound());
        assertThat(jdbc.queryForList("""
                select s.status from booking b join booking_status s on s.id = b.status_id
                where b.itinerary_id = ? and b.seats = 2
                """, String.class, UUID.fromString(id)))
            .containsExactly("PENDING_PAYMENT", "PENDING_PAYMENT");
    }

    // ----- Whose itinerary -----

    /** The API does not reveal that another tourist's itinerary exists. */
    @Test
    void anotherTouristsItineraryIsNotFound() throws Exception {
        String id = JsonPath.read(start(me, 2).andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(as(fixtures.tourist(), get(ITINERARIES + "/" + id))).andExpect(status().isNotFound());
    }

    @Test
    void requiresLoggingIn() throws Exception {
        mvc.perform(get(DRAFT)).andExpect(status().isUnauthorized());
    }

    @Test
    void isOnlyForTourists() throws Exception {
        String sub = UUID.randomUUID().toString();
        Jwt operator = KeycloakTokens.accessToken(sub, sub + "@example.test", KeycloakTokens.ADULT_BIRTH_DATE,
                "OPERATOR");

        mvc.perform(as(operator, get(DRAFT))).andExpect(status().isForbidden());
    }

    // ----- Helpers -----

    private ResultActions start(Jwt tourist, int seats) throws Exception {
        return mvc.perform(as(tourist, post(ITINERARIES).contentType(MediaType.APPLICATION_JSON)
                .content("{\"seats\": " + seats + "}")));
    }

    private ResultActions addTrip(Jwt tourist, Trip trip) throws Exception {
        return mvc.perform(as(tourist, post(DRAFT + "/trips").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\": \"" + trip.getId() + "\"}")));
    }

    /** The request carries this user's access token, which the mocked decoder accepts. */
    private MockHttpServletRequestBuilder as(Jwt token, MockHttpServletRequestBuilder request) {
        when(jwtDecoder.decode(token.getTokenValue())).thenReturn(token);
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token.getTokenValue());
    }
}
