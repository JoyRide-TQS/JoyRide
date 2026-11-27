package ua.tqs.joyride.integration.api.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.MaintenanceOutcome;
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
 * REST API of maintenance tickets (SCRUM-66, SCRUM-67): {@code POST/GET /api/v1/maintenance-tickets} and
 * {@code PUT /api/v1/maintenance-tickets/{id}/state}. SLA and lifecycle rules are unit-tested in
 * {@code MaintenanceSlaTest}, {@code MaintenanceTicketLifecycleTest}, {@code MaintenanceTicketServiceTest} and
 * {@code MaintenanceTicketStateServiceTest}; concurrency locks live in {@link OperatorConcurrencyIT}.
 */
@ApiIntegrationTest
@Transactional
class MaintenanceTicketControllerIT {

    private static final String TICKETS = "/api/v1/maintenance-tickets";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private MutableClock clock;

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
    private Hub hubA;
    private Vehicle bus;
    private Jwt operatorA;

    @BeforeEach
    void setUp() {
        clock.setInstant(NOW);
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        hubA = hubs.save(TestData.hub(companyA, null));
        bus = vehicle(companyA, hubA, "BUS-01", VehicleState.AVAILABLE);
        operatorA = fixtures.operatorOf(companyA);
    }

    @Test
    void opensATicketAndPutsTheVehicleUnderMaintenance() throws Exception {
        open(bus, "Flat tyre", "Front left tyre is flat", "HIGH")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.vehicleId").value(bus.getId().toString()))
            .andExpect(jsonPath("$.vehicleCode").value("BUS-01"))
            .andExpect(jsonPath("$.priority").value("HIGH"))
            .andExpect(jsonPath("$.state").value("OPEN"))
            .andExpect(jsonPath("$.openedAt").value("2026-12-01T10:00:00Z"))
            .andExpect(jsonPath("$.slaDeadline").value("2026-12-01T14:00:00Z"))
            .andExpect(jsonPath("$.overdue").value(false));

        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
        assertThat(tickets.count()).isEqualTo(1);
    }

    @Test
    void opensATicketForAReservedVehicleAndUnassignsOnlyScheduledTrips() throws Exception {
        Driver ana = driver(companyA);
        Trip scheduled = trip("Ria at sunset", Instant.parse("2026-12-02T16:00:00Z"),
            Instant.parse("2026-12-02T17:30:00Z"), TripState.SCHEDULED, bus, ana);
        Trip completed = trip("Morning canal", Instant.parse("2026-11-30T10:00:00Z"),
            Instant.parse("2026-11-30T11:00:00Z"), TripState.COMPLETED, bus, ana);
        setState(bus, VehicleState.RESERVED);

        open(bus, "Engine noise", null, "MEDIUM").andExpect(status().isCreated());

        em.flush();
        em.clear();
        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
        Trip left = trips.findById(scheduled.getId()).orElseThrow();
        assertThat(left.getVehicle()).isNull();
        assertThat(left.getDriver().getId()).isEqualTo(ana.getId());
        assertThat(trips.findById(completed.getId()).orElseThrow().getVehicle().getId()).isEqualTo(bus.getId());
    }

    @Test
    void listsOpenTicketsOfTheCompanyByDeadlineFiltersByStateAndFlagsOverdue() throws Exception {
        Vehicle tram = vehicle(companyA, hubA, "TRM-01", VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket overdue = ticket(tram, MaintenanceTicketState.ASSIGNED, NOW.minusSeconds(1));
        MaintenanceTicket onTime = ticket(tram, MaintenanceTicketState.IN_PROGRESS, NOW);
        MaintenanceTicket future = ticket(tram, MaintenanceTicketState.OPEN, NOW.plusSeconds(3600));
        ticket(tram, MaintenanceTicketState.CLOSED, NOW.minusSeconds(60));
        ticket(vehicle(companyB, hubs.save(TestData.hub(companyB, null)), "PRT-01", VehicleState.UNDER_MAINTENANCE),
            MaintenanceTicketState.OPEN, NOW.minusSeconds(10));

        mvc.perform(fixtures.as(operatorA, get(TICKETS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", contains(overdue.getId().toString(), onTime.getId().toString(),
                future.getId().toString())))
            .andExpect(jsonPath("$[*].overdue", contains(true, false, false)));

        mvc.perform(fixtures.as(operatorA, get(TICKETS).param("state", "ASSIGNED")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].id", contains(overdue.getId().toString())));

        mvc.perform(fixtures.as(operatorA, get(TICKETS).param("state", "LOST")))
            .andExpect(status().isBadRequest());
    }

    @Test
    void movesTicketThroughLifecycleAndClosesAsRepairedToFreeVehicle() throws Exception {
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket first = ticket(bus, MaintenanceTicketState.OPEN, NOW.plusSeconds(3600));
        MaintenanceTicket second = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW.plusSeconds(7200));

        changeState(first, Map.of("state", "ASSIGNED")).andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("ASSIGNED"));
        changeState(first, Map.of("state", "IN_PROGRESS")).andExpect(status().isOk())
            .andExpect(jsonPath("$.closedAt").value(nullValue()));

        // Closing first while second is still open keeps vehicle in maintenance
        close(first, "REPAIRED").andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("CLOSED"))
            .andExpect(jsonPath("$.slaMet").value(true))
            .andExpect(jsonPath("$.outcome").value("REPAIRED"))
            .andExpect(jsonPath("$.vehicleState").value("UNDER_MAINTENANCE"));

        // Closing last ticket makes vehicle available and removes it from open list
        close(second, "REPAIRED").andExpect(status().isOk())
            .andExpect(jsonPath("$.vehicleState").value("AVAILABLE"));

        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
        mvc.perform(fixtures.as(operatorA, get(TICKETS))).andExpect(status().isOk()).andExpect(jsonPath("$", empty()));
    }

    @Test
    void closingAsNotRepairableRetiresVehicleAndClosesSiblingTickets() throws Exception {
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket broken = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW.plusSeconds(3600));
        MaintenanceTicket sibling = ticket(bus, MaintenanceTicketState.OPEN, NOW.plusSeconds(7200));

        close(broken, "NOT_REPAIRABLE")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outcome").value("NOT_REPAIRABLE"))
            .andExpect(jsonPath("$.vehicleState").value("RETIRED"));

        em.flush();
        em.clear();
        assertThat(stateOf(bus)).isEqualTo(VehicleState.RETIRED);
        assertThat(vehicles.findById(bus.getId()).orElseThrow().isRepairable()).isFalse();
        MaintenanceTicket closedSibling = tickets.findById(sibling.getId()).orElseThrow();
        assertThat(stateOf(closedSibling)).isEqualTo(MaintenanceTicketState.CLOSED);
        assertThat(closedSibling.getOutcome()).isEqualTo(MaintenanceOutcome.NOT_REPAIRABLE);
    }

    @Test
    void cancellingTheLastOpenTicketMakesTheVehicleAvailable() throws Exception {
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket only = ticket(bus, MaintenanceTicketState.OPEN, NOW);

        changeState(only, Map.of("state", "CANCELLED"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("CANCELLED"))
            .andExpect(jsonPath("$.vehicleState").value("AVAILABLE"));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
    }

    @ParameterizedTest
    @CsvSource({
        "title,       ''",
        "title,       '   '",
        "priority,    ''",
        "priority,    CRITICAL",
        "vehicleId,   ''"
    })
    void refusesInvalidOpenTicketPayloads(String field, String value) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("vehicleId", bus.getId().toString());
        body.put("title", "Flat tyre");
        body.put("priority", "HIGH");
        if (value.isEmpty()) {
            body.remove(field);
        } else {
            body.put(field, value);
        }

        postTicket(body)
            .andExpect(status().isBadRequest())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.errors", hasKey(field)));
        assertThat(tickets.count()).isZero();
    }

    @Test
    void enforcesFieldLengthAndStateChangeValidation() throws Exception {
        open(bus, "x".repeat(256), null, "LOW").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey("title")));
        open(bus, "Long report", "x".repeat(2001), "LOW").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey("description")));

        MaintenanceTicket ticket = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW);
        changeState(ticket, Map.of()).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey("state")));
        changeState(ticket, Map.of("state", "FIXED")).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey("state")));
        changeState(ticket, Map.of("state", "CLOSED", "outcome", "MAYBE")).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors", hasKey("outcome")));
    }

    @Test
    void mapsBusinessRuleRefusalsOwnershipAndNotFound() throws Exception {
        // 422: vehicle state disallowing ticket
        setState(bus, VehicleState.INACTIVE);
        open(bus, "Flat tyre", null, "HIGH")
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

        // 422: closing ticket without outcome
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket active = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW);
        changeState(active, Map.of("state", "CLOSED"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail", containsString("repaired")));

        // 403: another company's vehicle and ticket
        Vehicle theirs = vehicle(companyB, hubs.save(TestData.hub(companyB, null)), "PRT-01",
            VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket theirTicket = ticket(theirs, MaintenanceTicketState.IN_PROGRESS, NOW);
        open(theirs, "Flat tyre", null, "HIGH").andExpect(status().isForbidden());
        close(theirTicket, "REPAIRED").andExpect(status().isForbidden());

        // 404: unknown vehicle and ticket
        postTicket(Map.of("vehicleId", UUID.randomUUID().toString(), "title", "Flat tyre", "priority", "HIGH"))
            .andExpect(status().isNotFound());
        mvc.perform(fixtures.as(operatorA, put(TICKETS + "/" + UUID.randomUUID() + "/state")
                .contentType(MediaType.APPLICATION_JSON).content("{\"state\": \"ASSIGNED\"}")))
            .andExpect(status().isNotFound());
    }

    @Test
    void requiresAnOperatorToken() throws Exception {
        Jwt tourist = fixtures.tourist();
        mvc.perform(get(TICKETS)).andExpect(status().isUnauthorized());
        mvc.perform(fixtures.as(tourist, get(TICKETS))).andExpect(status().isForbidden());
        mvc.perform(fixtures.as(tourist, post(TICKETS).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("vehicleId", bus.getId().toString(), "title", "Flat tyre",
                    "priority", "HIGH")))))
            .andExpect(status().isForbidden());
        mvc.perform(fixtures.as(tourist, put(TICKETS + "/" + UUID.randomUUID() + "/state")
                .contentType(MediaType.APPLICATION_JSON).content("{\"state\": \"ASSIGNED\"}")))
            .andExpect(status().isForbidden());
    }

    private ResultActions open(Vehicle vehicle, String title, String description, String priority) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("vehicleId", vehicle.getId().toString());
        body.put("title", title);
        body.put("description", description);
        body.put("priority", priority);
        return postTicket(body);
    }

    private ResultActions postTicket(Map<String, Object> body) throws Exception {
        return mvc.perform(fixtures.as(operatorA, post(TICKETS)
            .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))));
    }

    private ResultActions close(MaintenanceTicket ticket, String outcome) throws Exception {
        return changeState(ticket, Map.of("state", "CLOSED", "outcome", outcome));
    }

    private ResultActions changeState(MaintenanceTicket ticket, Map<String, ?> body) throws Exception {
        return mvc.perform(fixtures.as(operatorA, put(TICKETS + "/" + ticket.getId() + "/state")
            .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body))));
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

    private Trip trip(String title, Instant start, Instant end, TripState state, Vehicle vehicle, Driver driver) {
        Trip created = TestData.trip(companyA, hubA, vehicle);
        created.setTitle(title);
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
            + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setScheduledStart(start);
        created.setScheduledEnd(end);
        created.setDriver(driver);
        created.setStatus(tripStatuses.findByStatus(state).orElseThrow());
        return trips.save(created);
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

    private Driver driver(Company company) {
        Driver driver = TestData.driverWithUniqueLicence(company);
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

    private MaintenanceTicketState stateOf(MaintenanceTicket ticket) {
        return ticketStatuses.findById(tickets.findById(ticket.getId()).orElseThrow().getStatus().getId())
            .orElseThrow().getStatus();
    }
}
