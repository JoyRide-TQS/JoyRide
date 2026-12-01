package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.ApiTestConfiguration;

/**
 * Company rules of use where tourists meet them (SCRUM-70): per-company booking cutoff (BR12), payment hold (BR15)
 * and price stability on existing bookings (AC12).
 */
@ApiIntegrationTest
@Transactional
class CompanyBookingRulesIT {

    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String TRIPS = "/api/v1/trips";
    private static final Instant NOW = ApiTestConfiguration.NOW;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager em;

    @Autowired
    private TripRepository trips;

    @Autowired
    private BookingRepository bookings;

    private Jwt me;

    @BeforeEach
    void setUp() {
        me = fixtures.tourist();
    }

    @Test
    void enforcesPerCompanyBookingCutoffInBookingAndSearch() throws Exception {
        Trip strict = fixtures.trip("Strict company", VehicleCategory.MOLICEIRO,
            NOW.plus(Duration.ofMinutes(40)), 10);
        rulesOf(strict.getCompany(), 45, 15);
        Trip relaxed = fixtures.trip("Relaxed company", VehicleCategory.MOLICEIRO,
            NOW.plus(Duration.ofMinutes(40)), 10); // default 30 min cutoff

        // Search hides strict but lists relaxed
        mvc.perform(fixtures.as(me, get(TRIPS).param("date", "2026-12-01")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].title", hasItem("Relaxed company")))
            .andExpect(jsonPath("$[*].title", not(hasItem("Strict company"))));

        // Booking respects each company's cutoff
        book(me, strict, 1).andExpect(status().isUnprocessableContent());
        book(me, relaxed, 1).andExpect(status().isCreated());
    }

    @Test
    void appliesCompanyHoldTimeOnlyToNewBookingsAndReleasesSeatsAfterExpiry() throws Exception {
        Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(3)), 10);
        String before = bookingId(book(me, trip, 4).andExpect(jsonPath("$.expiresAt").value("2026-12-01T09:15:00Z")));

        // Changing company hold to 10 min only affects new bookings
        rulesOf(trip.getCompany(), 30, 10);
        String after = bookingId(book(fixtures.tourist(), trip, 1)
            .andExpect(jsonPath("$.expiresAt").value("2026-12-01T09:10:00Z")));
        assertThat(bookings.findById(UUID.fromString(before)).orElseThrow().getExpiresAt())
            .isEqualTo(Instant.parse("2026-12-01T09:15:00Z"));
        assertThat(bookings.findById(UUID.fromString(after)).orElseThrow().getExpiresAt())
            .isEqualTo(Instant.parse("2026-12-01T09:10:00Z"));

        // Past its own deadline, a booking no longer holds seats and cannot be paid
        em.flush();
        jdbc.update("update booking set expires_at = ? where id = ?::uuid",
            Timestamp.from(NOW.minusSeconds(1)), before);
        em.clear();

        mvc.perform(fixtures.as(me, get(TRIPS + "/" + trip.getId())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.seatsLeft").value(9));
        mvc.perform(fixtures.as(me, post(BOOKINGS + "/" + before + "/payments")
                .contentType(MediaType.APPLICATION_JSON).content("{\"method\": \"CARD\"}")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("expired")));
    }

    @Test
    void bookingKeepsThePriceItWasMadeAt() throws Exception {
        Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(3)), 10);
        String first = bookingId(book(me, trip, 2));

        trip.setPrice(new BigDecimal("20.00"));
        trips.saveAndFlush(trip);

        mvc.perform(fixtures.as(me, get(TRIPS + "/" + trip.getId()))).andExpect(jsonPath("$.price").value(20.00));
        book(fixtures.tourist(), trip, 2).andExpect(jsonPath("$.price").value(40.00));
        assertThat(bookings.findById(UUID.fromString(first)).orElseThrow().getPrice()).isEqualByComparingTo("30.00");
    }

    private void rulesOf(Company company, int cutoffMinutes, int holdMinutes) {
        em.flush();
        jdbc.update("""
                insert into company_rules (company_id, min_trip_minutes, max_trip_minutes, booking_cutoff_minutes,
                    payment_hold_minutes, min_energy_level, turnaround_gap_minutes)
                values (?, 30, 480, ?, ?, 30, 15)
                on conflict (company_id) do update set booking_cutoff_minutes = excluded.booking_cutoff_minutes,
                    payment_hold_minutes = excluded.payment_hold_minutes
                """, company.getId(), cutoffMinutes, holdMinutes);
    }

    private ResultActions book(Jwt tourist, Trip trip, int seats) throws Exception {
        return mvc.perform(fixtures.as(tourist, post(BOOKINGS).contentType(MediaType.APPLICATION_JSON)
            .content("{\"tripId\": \"" + trip.getId() + "\", \"seats\": " + seats + "}")));
    }

    private static String bookingId(ResultActions booked) throws Exception {
        String body = booked.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }
}
