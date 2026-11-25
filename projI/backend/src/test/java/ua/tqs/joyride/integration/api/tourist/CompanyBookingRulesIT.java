package ua.tqs.joyride.integration.api.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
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

import jakarta.persistence.EntityManager;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;

/**
 * The company's rules of use where tourists meet them (SCRUM-70): its booking cutoff (BR12) and payment hold (BR15),
 * read from the trip's company; a company that never saved its rules has the defaults (30 min and 15 min). A booking
 * keeps the price it was made at (AC12). "Now" is 2026-12-01 09:00 UTC; each test is rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import({TestcontainersConfiguration.class, BookingControllerIT.FixedClock.class, BookingFixtures.class})
class CompanyBookingRulesIT {

    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String TRIPS = "/api/v1/trips";
    private static final Instant NOW = BookingControllerIT.NOW;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Autowired
    private BookingFixtures fixtures;

    @Autowired
    private JdbcTemplate jdbc;

    /** The test's own transaction: flushed before plain SQL reads or changes what JPA saved, cleared after. */
    @Autowired
    private EntityManager em;

    @Autowired
    private TripRepository trips;

    @Autowired
    private BookingRepository bookings;

    private Jwt me;

    @BeforeEach
    void setUp() throws Exception {
        me = fixtures.tourist();
    }

    // ----- BR12: booking cutoff -----

    @Nested
    class BookingCutoff {

        @Test
        void aTripLeavingWithinTheCompanysCutoffCannotBeBooked() throws Exception { // AC11, BR12: 45 min
            Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofMinutes(40)), 10);
            rulesOf(trip.getCompany(), 45, 15);

            book(me, trip, 1).andExpect(status().isUnprocessableContent());
        }

        @Test
        void aTripLeavingAfterTheCompanysCutoffCanBeBooked() throws Exception {
            Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofMinutes(45)), 10);
            rulesOf(trip.getCompany(), 45, 15);

            book(me, trip, 1).andExpect(status().isCreated());
        }

        @Test
        void theDefaultCutoffIs30Minutes() throws Exception { // AC1
            Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofMinutes(40)), 10);

            book(me, trip, 1).andExpect(status().isCreated());
        }

        @Test
        void theSearchLeavesOutTripsWithinTheirCompanysCutoff() throws Exception { // BR12 per company
            Trip strict = fixtures.trip("Strict company", VehicleCategory.MOLICEIRO,
                    NOW.plus(Duration.ofMinutes(40)), 10);
            rulesOf(strict.getCompany(), 45, 15);
            Trip relaxed = fixtures.trip("Relaxed company", VehicleCategory.MOLICEIRO,
                    NOW.plus(Duration.ofMinutes(40)), 10);

            mvc.perform(as(me, get(TRIPS).param("date", "2026-12-01")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].title", hasItem("Relaxed company")))
                .andExpect(jsonPath("$[*].title", not(hasItem("Strict company"))));
            assertThat(relaxed.getId()).isNotEqualTo(strict.getId());
        }
    }

    // ----- BR15: payment hold -----

    @Nested
    class PaymentHold {

        @Test
        void aBookingHasTheCompanysTimeToPay() throws Exception { // AC11, BR15: 10 min
            Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(3)), 10);
            rulesOf(trip.getCompany(), 30, 10);

            book(me, trip, 2).andExpect(status().isCreated())
                .andExpect(jsonPath("$.expiresAt").value("2026-12-01T09:10:00Z"));
        }

        @Test
        void theDefaultTimeToPayIs15Minutes() throws Exception { // AC1
            Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(3)), 10);

            book(me, trip, 2).andExpect(jsonPath("$.expiresAt").value("2026-12-01T09:15:00Z"));
        }

        @Test
        void aBookingPastItsOwnDeadlineNoLongerHoldsItsSeats() throws Exception { // BR15
            Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(3)), 10);
            String id = bookingId(book(me, trip, 4));

            expiresAt(id, NOW.minusSeconds(1));

            mvc.perform(as(me, get(TRIPS + "/" + trip.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seatsLeft").value(10));
            mvc.perform(as(me, post(BOOKINGS + "/" + id + "/payments").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"method\": \"CARD\"}")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(containsString("expired")));
        }

        @Test
        void aBookingStillWithinItsOwnDeadlineHoldsItsSeats() throws Exception { // BR15: its deadline decides
            Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(3)), 10);
            String id = bookingId(book(me, trip, 4));
            // Made 20 minutes ago, past the default 15, but its company gave it until a minute from now
            em.flush();
            jdbc.update("update booking set created_at = ?, expires_at = ? where id = ?::uuid",
                    Timestamp.from(NOW.minus(Duration.ofMinutes(20))), Timestamp.from(NOW.plusSeconds(60)), id);
            em.clear();

            mvc.perform(as(me, get(TRIPS + "/" + trip.getId())))
                .andExpect(jsonPath("$.seatsLeft").value(6));
        }

        @Test
        void aNewHoldTimeAppliesOnlyToNewBookings() throws Exception {
            Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(3)), 10);
            String before = bookingId(book(me, trip, 1));

            rulesOf(trip.getCompany(), 30, 5);
            String after = bookingId(book(fixtures.tourist(), trip, 1));

            assertThat(bookings.findById(UUID.fromString(before)).orElseThrow().getExpiresAt())
                    .isEqualTo(Instant.parse("2026-12-01T09:15:00Z"));
            assertThat(bookings.findById(UUID.fromString(after)).orElseThrow().getExpiresAt())
                    .isEqualTo(Instant.parse("2026-12-01T09:05:00Z"));
        }
    }

    // ----- AC12: a booking keeps its price -----

    @Test
    void aBookingKeepsThePriceItWasMadeAt() throws Exception { // AC10, AC12
        Trip trip = fixtures.trip(VehicleCategory.MOLICEIRO, NOW.plus(Duration.ofHours(3)), 10);
        String first = bookingId(book(me, trip, 2));

        trip.setPrice(new BigDecimal("20.00"));
        trips.saveAndFlush(trip);

        mvc.perform(as(me, get(TRIPS + "/" + trip.getId()))).andExpect(jsonPath("$.price").value(20.00));
        book(fixtures.tourist(), trip, 2).andExpect(jsonPath("$.price").value(40.00));
        assertThat(bookings.findById(UUID.fromString(first)).orElseThrow().getPrice())
                .isEqualByComparingTo("30.00");
    }

    // ----- helpers -----

    /** The company's rules: the defaults, but with this booking cutoff and payment hold. */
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

    private void expiresAt(String bookingId, Instant at) {
        em.flush();
        jdbc.update("update booking set expires_at = ? where id = ?::uuid", Timestamp.from(at), bookingId);
        em.clear();
    }

    private ResultActions book(Jwt tourist, Trip trip, int seats) {
        try {
            return mvc.perform(as(tourist, post(BOOKINGS).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"tripId\": \"" + trip.getId() + "\", \"seats\": " + seats + "}")));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String bookingId(ResultActions booked) throws Exception {
        String body = booked.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private MockHttpServletRequestBuilder as(Jwt token, MockHttpServletRequestBuilder request) {
        when(jwtDecoder.decode(token.getTokenValue())).thenReturn(token);
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token.getTokenValue());
    }
}
