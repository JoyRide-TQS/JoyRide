package ua.tqs.joyride.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.tripsearch.TripSearchRow;
import ua.tqs.joyride.service.tourist.ItineraryRules;

/**
 * The demonstration data of the deployed platform (db/demo/R__demo_data.sql, "demo" profile) loads on an empty
 * database, gives the trip search something to show, and never loads again once the platform has data: a later deploy
 * must not overwrite or duplicate anything. It runs in its own database (this test's Spring context).
 */
@DataJpaTest
@ActiveProfiles("demo")
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DemoDataIT {

    private static final int COMPANIES = 3;
    private static final int TRIPS = 22;
    private static final String DEMO_TRIP = "de000000-0000-4000-8000-000000001001";

    @Autowired
    private TripRepository trips;

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void loadsOnAnEmptyDatabaseAndOffersEveryTrip() {
        assertThat(count("company")).isEqualTo(COMPANIES);
        assertThat(searchFromNow()).hasSize(TRIPS);
    }

    /** SCRUM-54 AC9: tourists only see trips with a vehicle and a driver. */
    @Test
    void everyTripHasAVehicleAndADriver() {
        assertThat(trips.findAll()).hasSize(TRIPS).allSatisfy(trip -> {
            assertThat(trip.getVehicle()).as(trip.getTitle() + " has a vehicle").isNotNull();
            assertThat(trip.getDriver()).as(trip.getTitle() + " has a driver").isNotNull();
        });
    }

    /** SCRUM-56: every driver holds a licence category, and a vehicle with a scheduled trip is RESERVED. */
    @Test
    void followsTheAssignmentRules() {
        assertThat(jdbc.queryForObject("select count(*) from driver d where not exists "
                + "(select 1 from driver_licence_category c where c.driver_id = d.id)", Long.class)).isZero();
        assertThat(jdbc.queryForList("select distinct v.code from vehicle v join trip t on t.vehicle_id = v.id "
                + "join trip_status ts on ts.id = t.status_id join vehicle_status vs on vs.id = v.status_id "
                + "where ts.status = 'SCHEDULED' and vs.status <> 'RESERVED'", String.class)).isEmpty();
        assertThat(jdbc.queryForList("select code from vehicle where energy_level is null or energy_level < 30",
                String.class)).isEmpty();
    }

    /** A vehicle or driver is never on two trips at once. */
    @Test
    void noVehicleNorDriverIsOnTwoTripsAtOnce() {
        assertThat(jdbc.queryForObject("select count(*) from trip a join trip b on a.id < b.id "
                + "and (a.vehicle_id = b.vehicle_id or a.driver_id = b.driver_id) "
                + "and a.scheduled_start < b.scheduled_end and b.scheduled_start < a.scheduled_end", Long.class))
                .isZero();
    }

    /** SCRUM-60: four trips of three companies on one day, one after another, that fit an itinerary (BR13). */
    @Test
    void hasADayOfTripsThatFormAnItinerary() {
        List<String> day = List.of("Market breakfast train", "Aveiro by tuk-tuk", "Afternoon kart session",
                "Moliceiro at golden hour");
        Instant dayStart = trips.findAll().stream().filter(trip -> trip.getTitle().equals("Market breakfast train"))
                .findFirst().orElseThrow().getScheduledStart();
        // Titles repeat on other days: only the trips of that day
        List<Trip> theDay = trips.findAll().stream()
                .filter(trip -> day.contains(trip.getTitle()))
                .filter(trip -> !trip.getScheduledStart().isBefore(dayStart))
                .filter(trip -> trip.getScheduledStart().isBefore(dayStart.plus(1, ChronoUnit.DAYS)))
                .sorted(Comparator.comparing(Trip::getScheduledStart))
                .toList();

        assertThat(theDay).extracting(Trip::getTitle).containsExactlyElementsOf(day);
        // Company ids, not names: the company is loaded lazily and this test has no session
        assertThat(theDay.stream().map(trip -> trip.getCompany().getId()).distinct()).hasSize(3);
        List<Trip> itinerary = new ArrayList<>();
        for (Trip trip : theDay) {
            ItineraryRules.ensureFits(itinerary, trip);
            itinerary.add(trip);
        }
    }

    /** Applied again (its checksum changed, or a new deploy), it leaves the platform's data as it is. */
    @Test
    void neverLoadsAgainOnceThePlatformHasData() {
        jdbc.update("update trip set title = 'Changed by an operator' where id = ?::uuid", DEMO_TRIP);
        try {
            jdbc.update("delete from flyway_schema_history where script like '%R__demo_data.sql'");
            flyway.migrate();

            assertThat(count("company")).isEqualTo(COMPANIES);
            assertThat(count("trip")).isEqualTo(TRIPS);
            assertThat(jdbc.queryForObject("select title from trip where id = ?::uuid", String.class, DEMO_TRIP))
                    .isEqualTo("Changed by an operator");
        } finally {
            jdbc.update("update trip set title = 'Ria by boat: the canals of Aveiro' where id = ?::uuid", DEMO_TRIP);
        }
    }

    private long count(String table) {
        Long rows = jdbc.queryForObject("select count(*) from " + table, Long.class);
        return rows == null ? 0 : rows;
    }

    private List<TripSearchRow> searchFromNow() {
        return trips.searchAvailable(Instant.now().plus(30, ChronoUnit.MINUTES), null, null, null, null,
                Instant.now());
    }
}
