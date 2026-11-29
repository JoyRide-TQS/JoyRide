package ua.tqs.joyride.integration.api.operator;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;
import ua.tqs.joyride.support.MutableClock;

/**
 * REST API of the operator's dashboard (SCRUM-69): {@code GET /api/v1/company/dashboard}, with optional
 * {@code hubId} and {@code includeRetired} parameters. Rules are unit-tested in {@code OperatorDashboardRulesTest} and
 * {@code OperatorDashboardServiceTest}; here we verify the real SQL aggregations, scoping, filters and security.
 */
@ApiIntegrationTest
@Transactional
class OperatorDashboardControllerIT {

    private static final String DASHBOARD = "/api/v1/company/dashboard";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager em;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private HubRepository hubs;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    @Autowired
    private VehicleTypeRepository vehicleTypes;

    @Autowired
    private DriverRepository drivers;

    @Autowired
    private TripRepository trips;

    @Autowired
    private TripStatusRepository tripStatuses;

    @Autowired
    private MaintenanceTicketRepository tickets;

    @Autowired
    private MaintenanceTicketStatusRepository ticketStatuses;

    private Company companyA;
    private Company companyB;
    private Hub harbour;
    private Hub station;
    private Hub hubOfB;
    private Jwt operatorA;

    @BeforeEach
    void setUp() {
        clock.setInstant(NOW);
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        harbour = hub(companyA, "Harbour");
        station = hub(companyA, "Station");
        hubOfB = hub(companyB, "Other Hub");
        operatorA = fixtures.operatorOf(companyA);
    }

    @Test
    void answersEmptySectionsAndZeroCountsWhenCompanyHasNoData() throws Exception {
        mvc.perform(fixtures.as(operatorA, get(DASHBOARD)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.vehicles", empty()))
            .andExpect(jsonPath("$.todayTrips", empty()))
            .andExpect(jsonPath("$.futureTrips", empty()))
            .andExpect(jsonPath("$.tickets", empty()))
            .andExpect(jsonPath("$.vehicleCounts.AVAILABLE").value(0))
            .andExpect(jsonPath("$.vehicleCounts.RETIRED").value(0));
    }

    @Test
    void aggregatesOnlyMyCompanysVehiclesTripsSeatsAndActiveTickets() throws Exception {
        Vehicle boat = vehicle(companyA, harbour, "BOAT-01", VehicleState.RESERVED);
        Vehicle retired = vehicle(companyA, station, "RT-01", VehicleState.RETIRED);
        Vehicle theirs = vehicle(companyB, hubOfB, "THEIRS-01", VehicleState.AVAILABLE);
        Driver ana = driver(companyA, "Ana", "Sample");

        Trip today = trip(companyA, harbour, "Salt pans", at("2026-12-01T15:00:00Z"), TripState.SCHEDULED, boat, ana);
        trip(companyA, harbour, "Dawn", at("2026-12-01T06:00:00Z"), TripState.COMPLETED, boat, ana);
        trip(companyA, station, "Tomorrow", at("2026-12-02T10:00:00Z"), TripState.SCHEDULED, null, null);
        trip(companyA, station, "Cancelled future", at("2026-12-03T10:00:00Z"), TripState.CANCELLED, null, null);
        trip(companyB, hubOfB, "Their trip", at("2026-12-01T15:00:00Z"), TripState.SCHEDULED, theirs, null);

        em.flush();
        booking(today, 2, "CONFIRMED", NOW.minus(2, ChronoUnit.DAYS));
        booking(today, 1, "PENDING_PAYMENT", NOW.minus(5, ChronoUnit.MINUTES));
        booking(today, 4, "PENDING_PAYMENT", NOW.minus(20, ChronoUnit.MINUTES)); // expired hold

        ticket(boat, "Overdue", MaintenanceTicketState.OPEN, NOW.minusSeconds(1));
        ticket(boat, "On time", MaintenanceTicketState.ASSIGNED, NOW);
        ticket(boat, "Done", MaintenanceTicketState.CLOSED, NOW.minusSeconds(60));
        ticket(theirs, "Their ticket", MaintenanceTicketState.OPEN, NOW.plusSeconds(3600));

        mvc.perform(fixtures.as(operatorA, get(DASHBOARD)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.vehicleCounts.RESERVED").value(1))
            .andExpect(jsonPath("$.vehicleCounts.RETIRED").value(1))
            .andExpect(jsonPath("$.vehicles[*].code", contains("BOAT-01"))) // hides RETIRED by default
            .andExpect(jsonPath("$.todayTrips[*].title", contains("Dawn", "Salt pans")))
            .andExpect(jsonPath("$.todayTrips[1].bookedSeats").value(3))
            .andExpect(jsonPath("$.todayTrips[1].driverName").value("Ana Sample"))
            .andExpect(jsonPath("$.futureTrips[*].title", contains("Tomorrow")))
            .andExpect(jsonPath("$.futureTrips[0].missingVehicle").value(true))
            .andExpect(jsonPath("$.futureTrips[0].missingDriver").value(true))
            .andExpect(jsonPath("$.tickets[*].title", contains("Overdue", "On time")))
            .andExpect(jsonPath("$.tickets[*].overdue", contains(true, false)));

        // includeRetired=true shows retired vehicles in list
        mvc.perform(fixtures.as(operatorA, get(DASHBOARD).param("includeRetired", "true")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.vehicles[*].code", contains("BOAT-01", retired.getCode())));
    }

    @Test
    void filtersEverySectionByHubAndEnforcesHubOwnership() throws Exception {
        Vehicle atHarbour = vehicle(companyA, harbour, "HAR-01", VehicleState.AVAILABLE);
        Vehicle atStation = vehicle(companyA, station, "STA-01", VehicleState.UNDER_MAINTENANCE);
        trip(companyA, harbour, "From harbour", at("2026-12-01T15:00:00Z"), TripState.SCHEDULED, atHarbour, null);
        trip(companyA, station, "From station", at("2026-12-01T16:00:00Z"), TripState.SCHEDULED, null, null);
        trip(companyA, station, "Station later", at("2026-12-05T11:00:00Z"), TripState.SCHEDULED, null, null);
        ticket(atHarbour, "Harbour ticket", MaintenanceTicketState.OPEN, NOW.plusSeconds(3600));
        ticket(atStation, "Station ticket", MaintenanceTicketState.OPEN, NOW.plusSeconds(7200));

        mvc.perform(fixtures.as(operatorA, get(DASHBOARD).param("hubId", station.getId().toString())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.vehicles[*].code", contains("STA-01")))
            .andExpect(jsonPath("$.vehicleCounts.UNDER_MAINTENANCE").value(1))
            .andExpect(jsonPath("$.vehicleCounts.AVAILABLE").value(0))
            .andExpect(jsonPath("$.todayTrips[*].title", contains("From station")))
            .andExpect(jsonPath("$.futureTrips[*].title", contains("Station later")))
            .andExpect(jsonPath("$.tickets[*].title", contains("Station ticket")));

        mvc.perform(fixtures.as(operatorA, get(DASHBOARD).param("hubId", hubOfB.getId().toString())))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.vehicles").doesNotExist());
        mvc.perform(fixtures.as(operatorA, get(DASHBOARD).param("hubId", UUID.randomUUID().toString())))
            .andExpect(status().isNotFound());
    }

    @Test
    void requiresAnOperatorToken() throws Exception {
        mvc.perform(get(DASHBOARD)).andExpect(status().isUnauthorized());
        mvc.perform(fixtures.as(fixtures.tourist(), get(DASHBOARD)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.vehicles").doesNotExist());
    }

    private static Instant at(String instant) {
        return Instant.parse(instant);
    }

    private Hub hub(Company company, String name) {
        Hub hub = TestData.hub(company, null);
        hub.setName(name);
        return hubs.save(hub);
    }

    private Vehicle vehicle(Company company, Hub hub, String code, VehicleState state) {
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        vehicle.setEnergyLevel(new BigDecimal("80"));
        vehicle.setLicenceCategory(LicenceCategory.D);
        return vehicles.save(vehicle);
    }

    private Driver driver(Company company, String firstName, String lastName) {
        Driver driver = TestData.driverWithUniqueLicence(company);
        driver.setFname(firstName);
        driver.setLname(lastName);
        driver.setLicenceCategories(EnumSet.of(LicenceCategory.D));
        return drivers.save(driver);
    }

    private Trip trip(Company company, Hub hub, String title, Instant start, TripState state, Vehicle vehicle,
            Driver driver) {
        Trip created = TestData.trip(company, hub, vehicle);
        created.setTitle(title);
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
            + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setScheduledStart(start);
        created.setScheduledEnd(start.plus(1, ChronoUnit.HOURS));
        created.setDriver(driver);
        created.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        return trips.save(created);
    }

    private void booking(Trip trip, int seats, String state, Instant createdAt) {
        jdbc.update("""
                insert into booking (id, seats, price, status_id, trip_id, created_at, expires_at)
                values (?, ?, 15.00, (select id from booking_status where status = ?), ?, ?, ?)
                """, UUID.randomUUID(), seats, state, trip.getId(), Timestamp.from(createdAt),
            Timestamp.from(createdAt.plus(15, ChronoUnit.MINUTES)));
    }

    private void ticket(Vehicle vehicle, String title, MaintenanceTicketState state, Instant deadline) {
        MaintenanceTicket ticket = new MaintenanceTicket();
        ticket.setVehicle(vehicle);
        ticket.setCompany(vehicle.getCompany());
        ticket.setTitle(title);
        ticket.setPriority(MaintenancePriority.HIGH);
        ticket.setOpenedAt(deadline.minus(4, ChronoUnit.HOURS));
        ticket.setSlaDeadline(deadline);
        ticket.setStatus(ticketStatuses.findByStatus(state).orElseThrow());
        tickets.save(ticket);
    }
}
