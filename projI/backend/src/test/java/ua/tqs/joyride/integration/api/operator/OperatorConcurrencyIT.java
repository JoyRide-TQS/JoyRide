package ua.tqs.joyride.integration.api.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.json.JsonMapper;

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
 * Concurrency and lock-ordering integration tests for operator workflows (SCRUM-56, SCRUM-57, SCRUM-66, SCRUM-67).
 * Kept separate from the transactional {@code *ControllerIT} classes so real commits and PostgreSQL row locks run
 * across threads while sharing the single {@link ApiIntegrationTest} context.
 */
@ApiIntegrationTest
class OperatorConcurrencyIT {

    private static final String TRIPS = "/api/v1/company/trips";
    private static final String TICKETS = "/api/v1/maintenance-tickets";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant START = Instant.parse("2026-12-02T16:00:00Z");
    private static final Instant END = Instant.parse("2026-12-02T17:30:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcTemplate jdbc;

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
    private Hub hubA;
    private Vehicle bus;
    private Jwt operatorA;

    @BeforeEach
    void setUp() {
        clock.setInstant(NOW);
        companyA = companies.save(TestData.company());
        hubA = hubs.save(TestData.hub(companyA, null));
        bus = vehicle("BUS-01", VehicleState.AVAILABLE);
        operatorA = fixtures.operatorOf(companyA);
    }

    @AfterEach
    void tearDown() {
        for (String table : List.of("maintenance_ticket", "trip", "vehicle", "driver", "hub", "operator", "users",
                "company")) {
            jdbc.update("delete from " + table);
        }
    }

    @Test
    void openingATicketAndReassigningATripAtTheSameTimeBothSucceed() throws Exception {
        Driver ana = driver("Ana", "AV-000001");
        setState(bus, VehicleState.RESERVED);
        Trip sunset = trip("Ria at sunset", START, END, bus, ana);
        Vehicle tram = vehicle("TRM-01", VehicleState.AVAILABLE);

        List<Integer> statuses = atTheSameTime(
            () -> openTicket(bus),
            () -> putJson(TRIPS + "/" + sunset.getId() + "/assignment", Map.of("vehicleId", tram.getId().toString())));

        assertThat(statuses).containsExactly(201, 200);
        assertThat(trips.findById(sunset.getId()).orElseThrow().getVehicle().getId()).isEqualTo(tram.getId());
        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    @Test
    void openingATicketWhileClosingTheLastOneLeavesTheVehicleInMaintenance() throws Exception {
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket last = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW.plusSeconds(3600));

        List<Integer> statuses = atTheSameTime(
            () -> openTicket(bus),
            () -> putJson(TICKETS + "/" + last.getId() + "/state",
                Map.of("state", "CLOSED", "outcome", "REPAIRED")));

        assertThat(statuses).containsExactly(201, 200);
        assertThat(stateOf(tickets.findById(last.getId()).orElseThrow())).isEqualTo(MaintenanceTicketState.CLOSED);
        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    @Test
    void closingAsNotRepairableAndChangingAnotherTicketNeverDeadlock() throws Exception {
        for (int round = 0; round < 5; round++) {
            Vehicle van = vehicle("VAN-0" + round, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket broken = ticket(van, MaintenanceTicketState.IN_PROGRESS, NOW.plusSeconds(3600));
            MaintenanceTicket other = ticket(van, MaintenanceTicketState.OPEN, NOW.plusSeconds(7200));

            List<Integer> statuses = atTheSameTime(
                () -> putJson(TICKETS + "/" + broken.getId() + "/state",
                    Map.of("state", "CLOSED", "outcome", "NOT_REPAIRABLE")),
                () -> putJson(TICKETS + "/" + other.getId() + "/state", Map.of("state", "ASSIGNED")));

            assertThat(statuses).isIn(List.of(200, 200), List.of(200, 422));
            assertThat(stateOf(van)).isEqualTo(VehicleState.RETIRED);
            assertThat(stateOf(tickets.findById(other.getId()).orElseThrow())).isEqualTo(MaintenanceTicketState.CLOSED);
        }
    }

    @Test
    void openingATicketAndDeactivatingNeverLeavesAnInactiveVehicleWithAnOpenTicket() throws Exception {
        List<Integer> statuses = atTheSameTime(
            () -> openTicket(bus),
            () -> putJson("/api/v1/vehicles/" + bus.getId() + "/state", Map.of("state", "INACTIVE")));

        assertThat(statuses).isIn(List.of(201, 422), List.of(422, 200));
        assertThat(stateOf(bus)).isIn(VehicleState.UNDER_MAINTENANCE, VehicleState.INACTIVE);
        boolean anyOpen = tickets.findAll().stream().anyMatch(t -> stateOf(t) == MaintenanceTicketState.OPEN);
        if (anyOpen) {
            assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
        }
    }

    @Test
    void sameDriverCannotBeAssignedToTwoOverlappingTripsAtOnce() throws Exception {
        Driver ana = driver("Ana", "AV-000001");
        Vehicle other = vehicle("BUS-02", VehicleState.AVAILABLE);
        Trip first = trip("Ria at sunset", START, END, null, null);
        Trip second = trip("Evening canal", Instant.parse("2026-12-02T17:00:00Z"),
            Instant.parse("2026-12-02T18:00:00Z"), null, null);

        List<Integer> statuses = atTheSameTime(
            () -> putJson(TRIPS + "/" + first.getId() + "/assignment",
                Map.of("vehicleId", bus.getId().toString(), "driverId", ana.getId().toString())),
            () -> putJson(TRIPS + "/" + second.getId() + "/assignment",
                Map.of("vehicleId", other.getId().toString(), "driverId", ana.getId().toString())));

        assertThat(statuses).containsExactlyInAnyOrder(200, 422);
        long assigned = trips.findAll().stream()
            .filter(t -> t.getDriver() != null && t.getDriver().getId().equals(ana.getId())).count();
        assertThat(assigned).isEqualTo(1);
    }

    @Test
    void twoTripsWithTheSameVehicleCannotStartAtTheSameTime() throws Exception {
        clock.setInstant(Instant.parse("2026-12-02T16:30:00Z"));
        setState(bus, VehicleState.RESERVED);
        Trip first = trip("Ria at sunset", START, END, bus, driver("Ana", "AV-000001"));
        Trip second = trip("Canal walk", START, END, bus, driver("Rui", "AV-000002"));

        List<Integer> statuses = atTheSameTime(
            () -> putJson(TRIPS + "/" + first.getId() + "/state",
                Map.of("state", "IN_PROGRESS", "at", "2026-12-02T16:05:00Z")),
            () -> putJson(TRIPS + "/" + second.getId() + "/state",
                Map.of("state", "IN_PROGRESS", "at", "2026-12-02T16:05:00Z")));

        assertThat(statuses).containsExactlyInAnyOrder(200, 422);
        assertThat(List.of(Map.entry(statuses.get(0), stateOf(first)), Map.entry(statuses.get(1), stateOf(second))))
            .containsExactlyInAnyOrder(Map.entry(200, TripState.IN_PROGRESS), Map.entry(422, TripState.SCHEDULED));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.IN_USE);
    }

    @Test
    void twoTripsWithTheSameDriverCannotStartAtTheSameTime() throws Exception {
        clock.setInstant(Instant.parse("2026-12-02T16:30:00Z"));
        setState(bus, VehicleState.RESERVED);
        Vehicle bus2 = vehicle("BUS-02", VehicleState.RESERVED);
        Driver ana = driver("Ana", "AV-000001");
        Trip first = trip("Ria at sunset", START, END, bus, ana);
        Trip second = trip("Canal walk", START, END, bus2, ana);

        List<Integer> statuses = atTheSameTime(
            () -> putJson(TRIPS + "/" + first.getId() + "/state",
                Map.of("state", "IN_PROGRESS", "at", "2026-12-02T16:05:00Z")),
            () -> putJson(TRIPS + "/" + second.getId() + "/state",
                Map.of("state", "IN_PROGRESS", "at", "2026-12-02T16:05:00Z")));

        assertThat(statuses).containsExactlyInAnyOrder(200, 422);
        assertThat(List.of(Map.entry(statuses.get(0), stateOf(first)), Map.entry(statuses.get(1), stateOf(second))))
            .containsExactlyInAnyOrder(Map.entry(200, TripState.IN_PROGRESS), Map.entry(422, TripState.SCHEDULED));
    }

    private int openTicket(Vehicle vehicle) throws Exception {
        return mvc.perform(fixtures.as(operatorA, post(TICKETS)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("vehicleId", vehicle.getId().toString(),
                    "title", "Flat tyre", "priority", "HIGH")))))
            .andReturn().getResponse().getStatus();
    }

    private int putJson(String path, Map<String, ?> body) throws Exception {
        return mvc.perform(fixtures.as(operatorA, put(path)
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))))
            .andReturn().getResponse().getStatus();
    }

    private static List<Integer> atTheSameTime(Callable<Integer> first, Callable<Integer> second) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Integer>> results = new ArrayList<>();
            for (Callable<Integer> request : List.of(first, second)) {
                results.add(pool.submit(() -> {
                    go.await();
                    return request.call();
                }));
            }
            go.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get(30, TimeUnit.SECONDS));
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    private MaintenanceTicket ticket(Vehicle vehicle, MaintenanceTicketState state, Instant deadline) {
        MaintenanceTicket ticket = new MaintenanceTicket();
        ticket.setVehicle(vehicle);
        ticket.setCompany(vehicle.getCompany());
        ticket.setTitle("Synthetic problem");
        ticket.setPriority(MaintenancePriority.HIGH);
        ticket.setOpenedAt(deadline.minusSeconds(4 * 3600L));
        ticket.setSlaDeadline(deadline);
        ticket.setStatus(ticketStatuses.findByStatus(state).orElseThrow());
        return tickets.save(ticket);
    }

    private Trip trip(String title, Instant start, Instant end, Vehicle vehicle, Driver driver) {
        Trip created = TestData.trip(companyA, hubA, vehicle);
        created.setTitle(title);
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
            + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setScheduledStart(start);
        created.setScheduledEnd(end);
        created.setCapacity(20);
        created.setPrice(new BigDecimal("15.00"));
        created.setDriver(driver);
        created.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        return trips.save(created);
    }

    private Vehicle vehicle(String code, VehicleState state) {
        Vehicle vehicle = TestData.vehicle(companyA, hubA);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        vehicle.setEnergyLevel(new BigDecimal("80"));
        vehicle.setLicenceCategory(LicenceCategory.D);
        return vehicles.save(vehicle);
    }

    private Driver driver(String firstName, String licenceNumber) {
        Driver driver = TestData.driver(companyA);
        driver.setFname(firstName);
        driver.setLname("Sample");
        driver.setLicenceNumber(licenceNumber);
        driver.setLicenceExpiry(LocalDate.of(2030, 12, 31));
        driver.setLicenceCategories(EnumSet.of(LicenceCategory.D));
        return drivers.save(driver);
    }

    private void setState(Vehicle vehicle, VehicleState state) {
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        vehicles.save(vehicle);
    }

    private VehicleState stateOf(Vehicle vehicle) {
        return vehicleStatuses.findById(vehicles.findById(vehicle.getId()).orElseThrow().getStatus().getId())
            .orElseThrow().getStatus();
    }

    private TripState stateOf(Trip trip) {
        return tripStatuses.findById(trips.findById(trip.getId()).orElseThrow().getStatus().getId())
            .orElseThrow().getStatus();
    }

    private MaintenanceTicketState stateOf(MaintenanceTicket ticket) {
        return ticketStatuses.findById(tickets.findById(ticket.getId()).orElseThrow().getStatus().getId())
            .orElseThrow().getStatus();
    }
}
