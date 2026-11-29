package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.BookingStatusRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.ApiTestConfiguration;

/**
 * REST API of bookings (SCRUM-59): {@code POST /api/v1/bookings}, {@code GET} and {@code PATCH /api/v1/bookings/{id}}.
 * Business rules are unit-tested in {@code BookingServiceTest}; concurrency lives in
 * {@link BookingAndItineraryTransactionsIT}.
 */
@ApiIntegrationTest
@Transactional
class BookingControllerIT {

    static final String BOOKINGS = "/api/v1/bookings";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final Instant NOW = ApiTestConfiguration.NOW;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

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

    @Test
    void booksSeatsReadsBookingAndAddsSeatsToUnpaidBooking() throws Exception {
        String id = bookingId(book(me, trip, 2)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.tripId").value(trip.getId().toString()))
            .andExpect(jsonPath("$.seats").value(2))
            .andExpect(jsonPath("$.price").value(30.00))
            .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
            .andExpect(jsonPath("$.expiresAt").value("2026-12-01T09:15:00Z")));

        mvc.perform(fixtures.as(me, get(BOOKINGS + "/" + id)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.seats").value(2));

        assertThat(bookings.findById(UUID.fromString(id))).hasValueSatisfying(booking -> {
            assertThat(booking.getTourist().getUser().getExternalId()).isEqualTo(me.getSubject());
            assertThat(booking.getCode()).isNull();
            assertThat(booking.getCreatedAt()).isEqualTo(NOW);
        });

        // Add seats while unpaid: price updates, expiry stays the same
        mvc.perform(fixtures.as(me, patch(BOOKINGS + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"seats\": 3}")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.seats").value(3))
            .andExpect(jsonPath("$.price").value(45.00))
            .andExpect(jsonPath("$.expiresAt").value("2026-12-01T09:15:00Z"));
    }

    @Test
    void mapsValidationAndRepresentativeRuleErrors() throws Exception {
        book(me, trip, 0)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.errors.seats").exists());

        // Not enough seats (BR11)
        Trip small = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(2)), 3);
        book(me, small, 4)
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail").value("Only 3 seats left on this trip."));

        // Confirmed booking cannot get more seats
        String id = bookingId(book(me, trip, 2));
        bookings.findById(UUID.fromString(id)).orElseThrow()
            .setStatus(statuses.findByStatus(BookingState.CONFIRMED).orElseThrow());
        mvc.perform(fixtures.as(me, patch(BOOKINGS + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"seats\": 3}")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("cancel")));
    }

    @Test
    void hidesUnknownUnassignedAndOtherTouristsResources() throws Exception {
        mvc.perform(fixtures.as(me, post(BOOKINGS).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\": \"" + UUID.randomUUID() + "\", \"seats\": 1}")))
            .andExpect(status().isNotFound());

        // Trip without driver is not offered to tourists
        fixtures.removeDriver(trip);
        book(me, trip, 1).andExpect(status().isNotFound());

        // Another tourist's booking is hidden as 404
        Trip available = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(2)), 10);
        String id = bookingId(book(me, available, 2));
        Jwt other = fixtures.tourist();
        mvc.perform(fixtures.as(other, get(BOOKINGS + "/" + id))).andExpect(status().isNotFound());
        mvc.perform(fixtures.as(other, patch(BOOKINGS + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"seats\": 3}")))
            .andExpect(status().isNotFound());
    }

    @Test
    void requiresATouristToken() throws Exception {
        mvc.perform(get(BOOKINGS + "/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
        Jwt operator = fixtures.tokenFor(UUID.randomUUID().toString(), "OPERATOR");
        book(operator, trip, 1).andExpect(status().isForbidden());
    }

    private ResultActions book(Jwt tourist, Trip target, int seats) throws Exception {
        return mvc.perform(fixtures.as(tourist, post(BOOKINGS).contentType(MediaType.APPLICATION_JSON)
            .content("{\"tripId\": \"" + target.getId() + "\", \"seats\": " + seats + "}")));
    }

    private static String bookingId(ResultActions booked) throws Exception {
        MvcResult result = booked.andExpect(status().isCreated()).andReturn();
        String id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(BOOKINGS + "/" + id);
        return id;
    }
}
