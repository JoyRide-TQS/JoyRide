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
 * migrations, so a new migration cannot break it unnoticed, and has what the k6 tests (src/test/k6) need: the trips
 * they book, the trips with the last 10 seats (SLO5) and something in every section of the operator dashboard (SLO8).
 * It runs in its own database (this test's Spring context).
 */
@DataJpaTest
@ActiveProfiles("loadtest")
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LoadTestDataIT {

    private static final UUID LOAD_TEST_TOURS = UUID.fromString("f1000000-0000-4000-8000-00000000c001");
    private static final String BOOKING_TRIP = "Load test train";
    private static final String LAST_SEATS = "Load test last seats";

    @Autowired
    private TripRepository trips;

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbc;

    /** SLO1, SLO3 and SLO4 book these; the company gives 1 minute to pay (BR15), so the k6 bookings free them fast. */
    @Test
    void offersTheBookingTripsWithAllTheirSeatsFree() {
        assertThat(searchFromNow()).filteredOn(row -> row.trip().getTitle().startsWith(BOOKING_TRIP))
                .hasSize(14 * 20)
                .allSatisfy(row -> {
                    assertThat(row.trip().getCapacity()).isEqualTo(100);
                    assertThat(row.bookedSeats()).isZero();
                });
        assertThat(jdbc.queryForObject("select payment_hold_minutes from company_rules where company_id = ?",
                Integer.class, LOAD_TEST_TOURS)).isEqualTo(1);
    }

    /** SLO5: 100 tourists race for the last 10 seats of one of these trips. */
    @Test
    void hasTripsWithExactlyTheLastTenSeatsLeft() {
        assertThat(searchFromNow()).filteredOn(row -> row.trip().getTitle().startsWith(LAST_SEATS))
                .hasSize(20)
                .allSatisfy(row -> assertThat(row.trip().getCapacity() - row.bookedSeats()).isEqualTo(10));
    }

    /** SLO8 names the fleet, today's trips and the tickets: each section of the dashboard has data. */
    @Test
    void givesEverySectionOfTheOperatorDashboardData() {
        assertThat(jdbc.queryForObject("""
                select count(*) from trip
                where company_id = ?
                and (scheduled_start at time zone 'Europe/Lisbon')::date = (now() at time zone 'Europe/Lisbon')::date
                """, Long.class, LOAD_TEST_TOURS)).isEqualTo(12);
        assertThat(jdbc.queryForList("""
                select s.status from maintenance_ticket t join maintenance_ticket_status s on s.id = t.status_id
                where t.company_id = ?
                """, String.class, LOAD_TEST_TOURS)).containsExactlyInAnyOrder("OPEN", "ASSIGNED", "IN_PROGRESS");
        assertThat(jdbc.queryForList("""
                select s.status from vehicle v join vehicle_status s on s.id = v.status_id
                where v.company_id = ? and s.status in ('UNDER_MAINTENANCE', 'RETIRED')
                """, String.class, LOAD_TEST_TOURS))
                .containsExactlyInAnyOrder("UNDER_MAINTENANCE", "UNDER_MAINTENANCE", "RETIRED");
    }

    /** Re-applied on every start: the fixed ids update the rows instead of adding more. */
    @Test
    void loadsAgainWithoutDuplicatingAnything() {
        List<String> tables = List.of("trip", "booking", "vehicle", "maintenance_ticket", "driver_licence_category");
        List<Long> before = tables.stream().map(this::count).toList();

        jdbc.update("delete from flyway_schema_history where script like '%R__loadtest_data.sql'");
        flyway.migrate();

        assertThat(tables.stream().map(this::count).toList()).isEqualTo(before);
    }

    private long count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Long.class);
    }

    private List<TripSearchRow> searchFromNow() {
        return trips.searchAvailable(cutoff(), null, LOAD_TEST_TOURS, null, null, Instant.now());
    }

    /** BR12: trips less than 30 minutes from departure are not offered. */
    private static Instant cutoff() {
        return Instant.now().plus(30, ChronoUnit.MINUTES);
    }
}
