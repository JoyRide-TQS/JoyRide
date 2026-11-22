package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.repository.tourist.BookingRepository;

/**
 * BR14, AC5: booking an itinerary is all or nothing. Not {@code @Transactional}: each request commits or rolls back
 * its own transaction, as in production, so a partial write would stay in the database and be seen here. The data is
 * deleted afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class ItineraryBookingAtomicityIT {

    private static final Instant TOMORROW_NINE = BookingControllerIT.NOW.plus(Duration.ofDays(1));
    private static final Instant UNPAID_SINCE = BookingControllerIT.NOW.minus(Duration.ofMinutes(15));

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private BookingFixtures fixtures;

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void deleteData() {
        fixtures.deleteCreated();
    }

    /** The last trip loses its seats after it was added: none of the trips is booked, and the draft stays a draft. */
    @Test
    void booksNothingWhenTheLastTripNoLongerHasSeats() throws Exception {
        Trip canal = fixtures.trip("Morning canal", VehicleCategory.MOLICEIRO, TOMORROW_NINE, 10);
        Trip tuktuk = fixtures.trip("Old town tuktuk", VehicleCategory.TUKTUK, TOMORROW_NINE.plus(Duration.ofHours(2)),
                10);
        Trip train = fixtures.trip("Beach train", VehicleCategory.TOURIST_TRAIN,
                TOMORROW_NINE.plus(Duration.ofHours(5)), 3);
        Jwt me = fixtures.tourist();
        perform(me, post(ItineraryControllerIT.ITINERARIES), "{\"seats\": 2}", 201);
        for (Trip trip : new Trip[] {canal, tuktuk, train}) {
            perform(me, post(ItineraryControllerIT.DRAFT + "/trips"), "{\"tripId\": \"" + trip.getId() + "\"}", 200);
        }
        perform(fixtures.tourist(), post(BookingControllerIT.BOOKINGS),
                "{\"tripId\": \"" + train.getId() + "\", \"seats\": 2}", 201);

        mvc.perform(as(me, post(ItineraryControllerIT.DRAFT + "/bookings")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("Beach train")));

        assertThat(bookings.seatsHeldOnTrip(canal.getId(), UNPAID_SINCE)).isZero();
        assertThat(bookings.seatsHeldOnTrip(tuktuk.getId(), UNPAID_SINCE)).isZero();
        assertThat(bookings.seatsHeldOnTrip(train.getId(), UNPAID_SINCE)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from booking where itinerary_id is not null", Integer.class))
                .isZero();
        mvc.perform(as(me, get(ItineraryControllerIT.DRAFT)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DRAFT"))
            .andExpect(jsonPath("$.trips[2].availability").value("FULL"))
            .andExpect(jsonPath("$.trips[2].unavailableReason").value("Not enough seats left for your group."));
    }

    private void perform(Jwt user, MockHttpServletRequestBuilder request, String body, int expectedStatus)
            throws Exception {
        mvc.perform(as(user, request.contentType(MediaType.APPLICATION_JSON).content(body)))
            .andExpect(status().is(expectedStatus));
    }

    private MockHttpServletRequestBuilder as(Jwt token, MockHttpServletRequestBuilder request) {
        when(jwtDecoder.decode(token.getTokenValue())).thenReturn(token);
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token.getTokenValue());
    }
}
