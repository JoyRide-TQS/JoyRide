package ua.tqs.joyride.integration.persistence.tourist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.ProblemReport;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.tourist.ProblemReportRepository;

/** Problems reported with vehicles (SCRUM-65, migration problem_report): what is kept and who it is listed to (BR3). */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class ProblemReportRepositoryIT {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");

    @Autowired
    private ProblemReportRepository reports;

    @Autowired
    private TestEntityManager em;

    @Autowired
    private JdbcTemplate jdbc;

    private Company company;
    private Vehicle vehicle;
    private Booking booking;

    @BeforeEach
    void setUp() {
        company = em.persist(TestData.company());
        vehicle = em.persist(TestData.vehicle(company, null));
        booking = bookingOf(company, vehicle);
    }

    @Test
    void keepsTheVehicleTheBookingAndALongDescription() {
        String longest = "x".repeat(2000);
        UUID id = reports.saveAndFlush(report(vehicle, booking, longest, NOW)).getId();
        em.clear();

        ProblemReport loaded = reports.findById(id).orElseThrow();

        assertThat(loaded.getVehicle().getId()).isEqualTo(vehicle.getId());
        assertThat(loaded.getBooking().getId()).isEqualTo(booking.getId());
        assertThat(loaded.getDescription()).isEqualTo(longest);
        assertThat(loaded.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void aBookingCanHaveSeveralReportsListedNewestFirst() {
        ProblemReport older = reports.save(report(vehicle, booking, "Flat tyre", NOW.minusSeconds(60)));
        ProblemReport newest = reports.save(report(vehicle, booking, "Broken seat", NOW));
        ProblemReport oldest = reports.saveAndFlush(report(vehicle, booking, "Dirty", NOW.minusSeconds(120)));
        em.clear();

        assertThat(reports.findAllOfCompany(company.getId())).containsExactly(newest, older, oldest);
    }

    @Test
    void listsOnlyTheReportsOfTheCompanysVehicles() {
        Company otherCompany = em.persist(TestData.company());
        Vehicle otherVehicle = em.persist(TestData.vehicle(otherCompany, null));
        ProblemReport mine = reports.save(report(vehicle, booking, "Flat tyre", NOW));
        ProblemReport theirs = reports.saveAndFlush(
                report(otherVehicle, bookingOf(otherCompany, otherVehicle), "Broken seat", NOW));
        em.clear();

        assertThat(reports.findAllOfCompany(company.getId())).containsExactly(mine);
        assertThat(reports.findAllOfCompany(otherCompany.getId())).containsExactly(theirs);
        assertThat(reports.findAllOfCompany(UUID.randomUUID())).isEmpty();
    }

    /** No extra query per report. */
    @Test
    void listsThemWithTheirVehicleBookingAndTripLoaded() {
        reports.saveAndFlush(report(vehicle, booking, "Flat tyre", NOW));
        em.clear();

        List<ProblemReport> listed = reports.findAllOfCompany(company.getId());

        assertThat(listed).singleElement().satisfies(report -> {
            assertThat(Hibernate.isInitialized(report.getVehicle())).isTrue();
            assertThat(Hibernate.isInitialized(report.getBooking())).isTrue();
            assertThat(Hibernate.isInitialized(report.getBooking().getTrip())).isTrue();
        });
    }

    @Test
    void keepsItsVehicleWhenTheTripGetsAnother() {
        UUID id = reports.saveAndFlush(report(vehicle, booking, "Flat tyre", NOW)).getId();
        booking.getTrip().setVehicle(em.persist(TestData.vehicle(company, null)));
        em.flush();
        em.clear();

        assertThat(reports.findById(id).orElseThrow().getVehicle().getId()).isEqualTo(vehicle.getId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"vehicle_id", "booking_id", "description", "created_at"})
    void theTableRefusesAReportWithoutAnyOfItsParts(String column) {
        UUID id = reports.saveAndFlush(report(vehicle, booking, "Flat tyre", NOW)).getId();
        String sql = "update problem_report set " + column + " = null where id = ?";

        assertThatThrownBy(() -> jdbc.update(sql, id)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void remembersWhatEachOperatorHasRead() {
        Operator operator = operator();
        Operator colleague = operator();
        ProblemReport read = reports.save(report(vehicle, booking, "Flat tyre", NOW));
        reports.saveAndFlush(report(vehicle, booking, "Broken seat", NOW));

        reports.markRead(read.getId(), operator.getUserId());
        reports.markRead(read.getId(), operator.getUserId());

        assertThat(reports.findIdsReadBy(operator.getUserId())).containsExactly(read.getId());
        assertThat(reports.findIdsReadBy(colleague.getUserId())).isEmpty();
    }

    // ----- Helpers -----

    private Operator operator() {
        Operator operator = new Operator();
        operator.setUser(em.persist(TestData.user()));
        operator.setCompany(company);
        return em.persistAndFlush(operator);
    }

    private Booking bookingOf(Company owner, Vehicle used) {
        Trip trip = em.persist(TestData.trip(owner, null, used));
        Booking created = new Booking();
        created.setTrip(trip);
        created.setSeats(1);
        return em.persist(created);
    }

    private static ProblemReport report(Vehicle vehicle, Booking booking, String description, Instant at) {
        ProblemReport report = new ProblemReport();
        report.setVehicle(vehicle);
        report.setBooking(booking);
        report.setDescription(description);
        report.setCreatedAt(at);
        return report;
    }
}
