package ua.tqs.joyride.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.tripsearch.TripSearchRow;

/**
 * The load test data (db/loadtest/R__loadtest_data.sql, "loadtest" profile) loads on PostgreSQL after the schema
 * migrations and gives the k6 tests (src/test/k6) what they book: the trips of "Load Test Tours" and the trips with
 * the last 10 seats of the overbooking race (SLO5). It runs in its own database (this test's Spring context).
 */
@DataJpaTest
@ActiveProfiles("loadtest")
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LoadTestDataIT {

    private static final UUID LOAD_TEST_TOURS = UUID.fromString("f1000000-0000-4000-8000-00000000c001");
    private static final String LAST_SEATS = "Load test last seats";
    private static final int BOOKING_TRIPS = 14 * 20;
    private static final int LAST_SEATS_TRIPS = 20;

    @Autowired
    private TripRepository trips;

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void offersEveryTripWithTheBookingTripsFree() {
        List<TripSearchRow> found = searchFromNow();

        assertThat(found).hasSize(BOOKING_TRIPS + LAST_SEATS_TRIPS);
        assertThat(found).filteredOn(row -> !row.trip().getTitle().startsWith(LAST_SEATS))
                .allSatisfy(row -> {
                    assertThat(row.trip().getCapacity()).isEqualTo(100);
                    assertThat(row.bookedSeats()).isZero();
                });
    }

    /** SLO5: 100 tourists race for the last 10 seats of one of these trips. */
    @Test
    void hasTripsWithExactlyTheLastTenSeatsLeft() {
        assertThat(searchFromNow()).filteredOn(row -> row.trip().getTitle().startsWith(LAST_SEATS))
                .hasSize(LAST_SEATS_TRIPS)
                .allSatisfy(row -> assertThat(row.trip().getCapacity() - row.bookedSeats()).isEqualTo(10));
    }

    /** Re-applied on every start: the fixed ids update the rows instead of adding more. */
    @Test
    void loadsAgainWithoutDuplicatingAnything() {
        long tripsBefore = jdbc.queryForObject("select count(*) from trip", Long.class);
        long bookingsBefore = jdbc.queryForObject("select count(*) from booking", Long.class);
        long licencesBefore = jdbc.queryForObject("select count(*) from driver_licence_category", Long.class);

        jdbc.update("delete from flyway_schema_history where script like '%R__loadtest_data.sql'");
        flyway.migrate();

        assertThat(jdbc.queryForObject("select count(*) from trip", Long.class)).isEqualTo(tripsBefore);
        assertThat(jdbc.queryForObject("select count(*) from booking", Long.class)).isEqualTo(bookingsBefore);
        assertThat(jdbc.queryForObject("select count(*) from driver_licence_category", Long.class))
                .isEqualTo(licencesBefore);
    }

    private List<TripSearchRow> searchFromNow() {
        return trips.searchAvailable(cutoff(), null, LOAD_TEST_TOURS, null, null, Instant.now());
    }

    /** BR12: trips less than 30 minutes from departure are not offered. */
    private static Instant cutoff() {
        return Instant.now().plus(30, ChronoUnit.MINUTES);
    }
}
