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
 * The development data (db/dev/R__dev_data.sql, "dev" profile) loads on PostgreSQL after the schema migrations and
 * gives the trip search something to show. It runs in its own database (this test's Spring context), so it never
 * mixes with the data of other tests.
 */
@DataJpaTest
@ActiveProfiles("dev")
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DevDataIT {

    private static final int UPCOMING_TRIPS = 16;

    @Autowired
    private TripRepository trips;

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void offersItsUpcomingTripsButNotTheCancelledNorTheLastMinuteOne() {
        List<TripSearchRow> found = searchFromNow();

        assertThat(found).hasSize(UPCOMING_TRIPS);
        assertThat(found).extracting(row -> row.trip().getTitle())
                .doesNotContain("Moliceiro morning tour (cancelled)", "Last-minute kart lap");
    }

    @Test
    void hasFullAndAlmostFullTrips() {
        List<TripSearchRow> found = searchFromNow();

        assertThat(found).filteredOn(row -> row.bookedSeats() >= row.trip().getCapacity())
                .extracting(row -> row.trip().getTitle())
                .containsExactlyInAnyOrder("Sunset tuk-tuk to the lighthouse", "Solo kart challenge");
        assertThat(found).filteredOn(row -> row.trip().getTitle().startsWith("Old town ride"))
                .singleElement().extracting(TripSearchRow::bookedSeats).isEqualTo(2L);
    }

    /** BR15: an unpaid booking holds its seats for 15 minutes only; the one in the data is an hour old. */
    @Test
    void anExpiredUnpaidBookingDoesNotTakeSeats() {
        assertThat(searchFromNow()).filteredOn(row -> row.trip().getTitle().startsWith("Ria by boat"))
                .singleElement().extracting(TripSearchRow::bookedSeats).isEqualTo(5L);
    }

    @Test
    void hasTheSameDeparturePointInTwoCompanies() {
        List<TripSearchRow> fromCentro =
                trips.searchAvailable(cutoff(), null, null, null, "Hub Centro", unpaidSince());

        assertThat(fromCentro).extracting(row -> row.trip().getCompany().getName())
                .contains("Ria Tours", "Costa Nova Rides");
    }

    /** SCRUM-54 AC9: tourists only see trips with a vehicle and a driver, so every development trip has both. */
    @Test
    void everyTripHasAVehicleAndADriver() {
        assertThat(trips.findAll()).isNotEmpty().allSatisfy(trip -> {
            assertThat(trip.getVehicle()).as(trip.getTitle() + " has a vehicle").isNotNull();
            assertThat(trip.getDriver()).as(trip.getTitle() + " has a driver").isNotNull();
        });
    }

    /**
     * SCRUM-56: every driver holds a licence category; a vehicle with a scheduled trip is RESERVED; and every vehicle has
     * the energy a trip needs, so the operator can try assigning them.
     */
    @Test
    void followsTheAssignmentRules() {
        assertThat(jdbc.queryForObject("select count(*) from driver d where not exists "
                + "(select 1 from driver_licence_category c where c.driver_id = d.id)", Long.class)).isZero();
        assertThat(jdbc.queryForList("select distinct v.code from vehicle v join trip t on t.vehicle_id = v.id "
                + "join trip_status ts on ts.id = t.status_id join vehicle_status vs on vs.id = v.status_id "
                + "where ts.status = 'SCHEDULED' and vs.status <> 'RESERVED'", String.class)).isEmpty();
        assertThat(jdbc.queryForList("select code from vehicle where energy_level is null or energy_level < 20",
                String.class)).isEmpty();
    }

    /** SCRUM-60: four trips of three companies on one day, one after another, that fit an itinerary (BR13). */
    @Test
    void hasADayOfTripsThatFormAnItinerary() {
        List<String> day = List.of("Market breakfast train", "Aveiro by tuk-tuk", "Afternoon kart session",
                "Moliceiro at golden hour");
        List<Trip> theDay = trips.findAll().stream()
                .filter(trip -> day.contains(trip.getTitle()))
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

    /**
     * SCRUM-69: the operator dashboard of Ria Tours has a vehicle in maintenance with an overdue and an assigned ticket,
     * and a retired vehicle to hide; neither is on a trip.
     */
    @Test
    void givesTheOperatorDashboardTicketsAndARetiredVehicle() {
        assertThat(jdbc.queryForList("""
                select t.title from maintenance_ticket t join maintenance_ticket_status s on s.id = t.status_id
                where t.company_id = 'd0000000-0000-4000-8000-00000000c001' and s.status = 'OPEN'
                    and t.sla_deadline < now()
                """, String.class)).containsExactly("Broken rudder");
        assertThat(jdbc.queryForList("""
                select t.title from maintenance_ticket t join maintenance_ticket_status s on s.id = t.status_id
                where t.company_id = 'd0000000-0000-4000-8000-00000000c001' and s.status = 'ASSIGNED'
                    and t.sla_deadline > now()
                """, String.class)).containsExactly("Torn seat");
        assertThat(jdbc.queryForList("""
                select v.code || ' ' || s.status from vehicle v join vehicle_status s on s.id = v.status_id
                where v.code in ('RT-MOL-03', 'RT-TUK-02') order by v.code
                """, String.class)).containsExactly("RT-MOL-03 UNDER_MAINTENANCE", "RT-TUK-02 RETIRED");
        assertThat(jdbc.queryForObject("""
                select count(*) from trip t join vehicle v on v.id = t.vehicle_id
                where v.code in ('RT-MOL-03', 'RT-TUK-02')
                """, Long.class)).isZero();
    }

    /**
     * SCRUM-72: the revenue dashboard has payments confirmed on several days of the last 30, each split into company
     * parts that add up to it (BR25), and a refund.
     */
    @Test
    void givesTheRevenueDashboardPaymentsOnSeveralDaysAndARefund() {
        assertThat(jdbc.queryForObject("""
                select count(distinct (p.confirmed_at at time zone 'Europe/Lisbon')::date) from payment p
                where p.confirmed_at > now() - interval '30 days'
                """, Long.class)).isGreaterThanOrEqualTo(3);
        assertThat(jdbc.queryForObject("""
                select count(*) from payment p
                where p.confirmed_at is not null
                    and p.amount <> (select sum(a.amount) from payment_alloc a where a.payment_id = p.id)
                """, Long.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from refund", Long.class)).isEqualTo(1);
    }

    /** Applied again on every start: it updates its rows and never duplicates them. */
    @Test
    void runningAgainUpdatesTheDataInsteadOfDuplicatingIt() {
        flyway.migrate();

        assertThat(searchFromNow()).hasSize(UPCOMING_TRIPS);
    }

    private List<TripSearchRow> searchFromNow() {
        return trips.searchAvailable(cutoff(), null, null, null, null, unpaidSince());
    }

    /** BR12: trips less than 30 minutes from departure are not offered. */
    private static Instant cutoff() {
        return Instant.now().plus(30, ChronoUnit.MINUTES);
    }

    /** BR15: unpaid bookings made in the last 15 minutes still hold their seats. */
    private static Instant unpaidSince() {
        return Instant.now().minus(15, ChronoUnit.MINUTES);
    }
}
