package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.ApiTestConfiguration;

/**
 * REST API of itineraries (SCRUM-60): {@code /api/v1/itineraries} and {@code /api/v1/itineraries/draft}. Rules are
 * unit-tested in {@code ItineraryRulesTest} and {@code ItineraryServiceTest}; atomicity and concurrency live in
 * {@link BookingAndItineraryTransactionsIT}.
 */
@ApiIntegrationTest
@Transactional
class ItineraryControllerIT {

    static final String ITINERARIES = "/api/v1/itineraries";
    static final String DRAFT = ITINERARIES + "/draft";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final Instant TOMORROW_NINE = ApiTestConfiguration.NOW.plus(Duration.ofDays(1));

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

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

    @Test
    void buildsEditsAndBooksADraftItinerary() throws Exception {
        Trip lateCanal = fixtures.trip("Late canal", VehicleCategory.MOLICEIRO,
            TOMORROW_NINE.plus(Duration.ofMinutes(30)), 10);

        String draftId = JsonPath.read(start(me, 2)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("DRAFT"))
            .andExpect(jsonPath("$.bookable").value(false))
            .andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(fixtures.as(me, get(DRAFT))).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(draftId));

        // Add trips (sorted chronologically)
        addTrip(me, tuktuk).andExpect(status().isOk());
        addTrip(me, canal)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.trips[0].title").value("Morning canal"))
            .andExpect(jsonPath("$.trips[1].title").value("Old town tuktuk"))
            .andExpect(jsonPath("$.totalPrice").value(60.00))
            .andExpect(jsonPath("$.bookable").value(true));

        // Replace trip, update seats, remove trip
        mvc.perform(fixtures.as(me, put(DRAFT + "/trips/" + canal.getId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\": \"" + lateCanal.getId() + "\"}")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.trips[0].title").value("Late canal"));
        mvc.perform(fixtures.as(me, patch(DRAFT).contentType(MediaType.APPLICATION_JSON).content("{\"seats\": 3}")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalPrice").value(90.00));

        // Book the draft -> creates one PENDING_PAYMENT booking per trip
        String bookedId = JsonPath.read(mvc.perform(fixtures.as(me, post(DRAFT + "/bookings")))
            .andExpect(status().isCreated())
            .andExpect(header().string(HttpHeaders.LOCATION, containsString(ITINERARIES + "/")))
            .andExpect(jsonPath("$.status").value("BOOKED"))
            .andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(fixtures.as(me, get(ITINERARIES + "/" + bookedId)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("BOOKED"));
        mvc.perform(fixtures.as(me, get(DRAFT))).andExpect(status().isNotFound());
        assertThat(jdbc.queryForList("""
                select s.status from booking b join booking_status s on s.id = b.status_id
                where b.itinerary_id = ? and b.seats = 3
                """, String.class, UUID.fromString(bookedId)))
            .containsExactly("PENDING_PAYMENT", "PENDING_PAYMENT");
    }

    @Test
    void removesTripAndDiscardsDraft() throws Exception {
        start(me, 2).andExpect(status().isCreated());
        addTrip(me, canal).andExpect(status().isOk());
        addTrip(me, tuktuk).andExpect(status().isOk());

        mvc.perform(fixtures.as(me, delete(DRAFT + "/trips/" + tuktuk.getId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.trips.length()").value(1));
        mvc.perform(fixtures.as(me, delete(DRAFT + "/trips/" + tuktuk.getId()))).andExpect(status().isNotFound());

        mvc.perform(fixtures.as(me, delete(DRAFT))).andExpect(status().isNoContent());
        mvc.perform(fixtures.as(me, get(DRAFT))).andExpect(status().isNotFound());
    }

    @Test
    void mapsValidationBrokenRulesAndNotFoundErrors() throws Exception {
        mvc.perform(fixtures.as(me, get(DRAFT))).andExpect(status().isNotFound());

        start(me, 0)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.errors.seats").exists());

        start(me, 2).andExpect(status().isCreated());
        // Second draft -> 422
        start(me, 3).andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("already building")));

        // Missing tripId -> 400; unknown / unassigned trip -> 404
        mvc.perform(fixtures.as(me, post(DRAFT + "/trips").contentType(MediaType.APPLICATION_JSON).content("{}")))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.tripId").exists());
        mvc.perform(fixtures.as(me, post(DRAFT + "/trips").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\": \"" + UUID.randomUUID() + "\"}")))
            .andExpect(status().isNotFound());
        fixtures.removeDriver(tuktuk);
        addTrip(me, tuktuk).andExpect(status().isNotFound());

        // Overlapping trip (BR13) -> 422
        addTrip(me, canal).andExpect(status().isOk());
        Trip overlapping = fixtures.trip("Overlapping", VehicleCategory.MOLICEIRO,
            canal.getScheduledEnd().minusSeconds(1), 10);
        addTrip(me, overlapping)
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("overlaps \"Morning canal\"")));
    }

    @Test
    void enforcesOwnershipAndTouristRole() throws Exception {
        String id = JsonPath.read(start(me, 2).andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(fixtures.as(fixtures.tourist(), get(ITINERARIES + "/" + id))).andExpect(status().isNotFound());
        mvc.perform(get(DRAFT)).andExpect(status().isUnauthorized());
        mvc.perform(fixtures.as(fixtures.tokenFor(UUID.randomUUID().toString(), "OPERATOR"), get(DRAFT)))
            .andExpect(status().isForbidden());
    }

    private ResultActions start(Jwt tourist, int seats) throws Exception {
        return mvc.perform(fixtures.as(tourist, post(ITINERARIES).contentType(MediaType.APPLICATION_JSON)
            .content("{\"seats\": " + seats + "}")));
    }

    private ResultActions addTrip(Jwt tourist, Trip trip) throws Exception {
        return mvc.perform(fixtures.as(tourist, post(DRAFT + "/trips").contentType(MediaType.APPLICATION_JSON)
            .content("{\"tripId\": \"" + trip.getId() + "\"}")));
    }
}
