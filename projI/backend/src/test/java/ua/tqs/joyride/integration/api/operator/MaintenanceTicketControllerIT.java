package ua.tqs.joyride.integration.api.operator;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.config.ClockConfig;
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
import ua.tqs.joyride.support.TestCurrentUserConfiguration;
import ua.tqs.joyride.support.TestCurrentUserProvider;

/**
 * REST API of opening a maintenance ticket with an SLA deadline (SCRUM-66): {@code POST /api/v1/maintenance-tickets}
 * and {@code GET /api/v1/maintenance-tickets}; and of moving it through its lifecycle and closing it (SCRUM-67):
 * {@code PUT /api/v1/maintenance-tickets/{id}/state}. Real vehicles, trips and tickets in PostgreSQL. "Now" is
 * 2026-12-01 10:00 UTC (10:00 in Lisbon).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class,
    MaintenanceTicketControllerIT.FixedClock.class})
@SuppressWarnings("java:S1192") // the same texts in several requests read better inline
class MaintenanceTicketControllerIT {

    private static final String TICKETS = "/api/v1/maintenance-tickets";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {

        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE);
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestCurrentUserProvider currentUser;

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
    private Company companyB;
    private Hub hubA;
    private Vehicle bus;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.requestSpecification = new RequestSpecBuilder()
            .addHeader("Authorization", "Bearer " + TestCurrentUserProvider.BEARER_TOKEN).build();
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        hubA = hubs.save(TestData.hub(companyA, null));
        bus = vehicle(companyA, hubA, "BUS-01", VehicleState.AVAILABLE);
        currentUser.logInAsOperatorOf(companyA.getId());
    }

    @AfterEach
    void tearDown() {
        RestAssured.reset();
        currentUser.logOut();
        // Children before parents, for the foreign keys; a driver's licence categories go with the driver
        for (String table : List.of("maintenance_ticket", "trip", "vehicle", "driver", "hub", "company")) {
            jdbc.update("delete from " + table);
        }
    }

    // ----- AC1: open a ticket for an available vehicle -----

    @Test
    void opensATicketAndPutsTheVehicleUnderMaintenance() { // AC1, BR5
        open(bus, "Flat tyre", "Front left tyre is flat", "HIGH").then().statusCode(201)
            .body("id", notNullValue())
            .body("vehicleId", equalTo(bus.getId().toString()))
            .body("vehicleCode", equalTo("BUS-01"))
            .body("title", equalTo("Flat tyre"))
            .body("description", equalTo("Front left tyre is flat"))
            .body("priority", equalTo("HIGH"))
            .body("state", equalTo("OPEN"))
            .body("openedAt", equalTo("2026-12-01T10:00:00Z"))
            .body("slaDeadline", equalTo("2026-12-01T14:00:00Z"))
            .body("overdue", equalTo(false));

        MaintenanceTicket saved = onlyTicket();
        assertThat(saved.getVehicle().getId()).isEqualTo(bus.getId());
        assertThat(saved.getCompany().getId()).isEqualTo(companyA.getId());
        assertThat(stateOf(saved)).isEqualTo(MaintenanceTicketState.OPEN);
        assertThat(saved.getPriority()).isEqualTo(MaintenancePriority.HIGH);
        assertThat(saved.getOpenedAt()).isEqualTo(NOW);
        assertThat(saved.getSlaDeadline()).isEqualTo(Instant.parse("2026-12-01T14:00:00Z"));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    @Test
    void theTicketAppearsInTheCompanysListOfOpenTickets() { // AC1
        String id = open(bus, "Flat tyre", null, "HIGH").then().statusCode(201).extract().path("id");

        given().when().get(TICKETS).then().statusCode(200)
            .body("id", contains(id))
            .body("state", contains("OPEN"))
            .body("vehicleCode", contains("BUS-01"));
    }

    @Test
    void theVehicleAppearsUnderMaintenanceInTheFleet() { // AC1
        open(bus, "Flat tyre", null, "HIGH").then().statusCode(201);

        given().when().get("/api/v1/vehicles/" + bus.getId()).then().statusCode(200)
            .body("state", equalTo("UNDER_MAINTENANCE"));
    }

    // ----- AC2: the SLA deadline depends on the priority (BR29) -----

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
        "HIGH,   2026-12-01T14:00:00Z", // 14:00 the same day
        "MEDIUM, 2026-12-02T10:00:00Z", // 10:00 the next day
        "LOW,    2026-12-04T10:00:00Z", // 10:00 three days later
    })
    void theSlaDeadlineDependsOnThePriority(String priority, String deadline) { // AC2, BR29
        open(bus, "Flat tyre", null, priority).then().statusCode(201)
            .body("priority", equalTo(priority))
            .body("slaDeadline", equalTo(deadline));

        assertThat(onlyTicket().getSlaDeadline()).isEqualTo(Instant.parse(deadline));
    }

    // ----- AC3: a reserved vehicle; its scheduled trips lose it and keep their driver (agreed with the PO) -----

    @Test
    void opensATicketForAReservedVehicleWhichLeavesItsScheduledTrips() { // AC3
        Driver ana = driver(companyA);
        Trip sunset = trip("Ria at sunset", Instant.parse("2026-12-02T16:00:00Z"),
                Instant.parse("2026-12-02T17:30:00Z"), TripState.SCHEDULED, bus, ana);
        Trip earlier = trip("Morning canal", Instant.parse("2026-11-30T10:00:00Z"),
                Instant.parse("2026-11-30T11:00:00Z"), TripState.COMPLETED, bus, ana);
        setState(bus, VehicleState.RESERVED);

        open(bus, "Engine noise", null, "MEDIUM").then().statusCode(201).body("state", equalTo("OPEN"));

        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
        Trip left = trips.findById(sunset.getId()).orElseThrow();
        assertThat(left.getVehicle()).isNull();
        assertThat(left.getDriver().getId()).isEqualTo(ana.getId());
        assertThat(trips.findById(earlier.getId()).orElseThrow().getVehicle().getId()).isEqualTo(bus.getId());
        given().when().get("/api/v1/company/trips/" + sunset.getId()).then().statusCode(200)
            .body("vehicleId", nullValue())
            .body("visibleToTourists", equalTo(false));
    }

    // ----- AC4: a vehicle under maintenance can't be assigned to a trip (BR7) -----

    @Test
    void aVehicleUnderMaintenanceCannotBeAssignedToATrip() { // AC4, BR7
        Trip sunset = trip("Ria at sunset", Instant.parse("2026-12-02T16:00:00Z"),
                Instant.parse("2026-12-02T17:30:00Z"), TripState.SCHEDULED, null, null);
        open(bus, "Flat tyre", null, "HIGH").then().statusCode(201);

        given().contentType(ContentType.JSON).body(Map.of("vehicleId", bus.getId().toString()))
            .when().put("/api/v1/company/trips/" + sunset.getId() + "/assignment")
            .then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("The vehicle is not available"));
        given().when().get("/api/v1/company/trips/" + sunset.getId() + "/assignable-vehicles").then().statusCode(200)
            .body("$", empty());

        assertThat(trips.findById(sunset.getId()).orElseThrow().getVehicle()).isNull();
    }

    // ----- AC5: another ticket for a vehicle already under maintenance -----

    @Test
    void opensAnotherTicketForAVehicleAlreadyUnderMaintenance() { // AC5
        open(bus, "Flat tyre", null, "HIGH").then().statusCode(201);

        open(bus, "Broken mirror", null, "LOW").then().statusCode(201).body("state", equalTo("OPEN"));

        assertThat(tickets.findAll()).hasSize(2)
            .allSatisfy(ticket -> assertThat(stateOf(ticket)).isEqualTo(MaintenanceTicketState.OPEN));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    // ----- AC6: a vehicle in a state that doesn't allow a ticket -----

    @ParameterizedTest
    @EnumSource(value = VehicleState.class, names = {"IN_USE", "INACTIVE", "RETIRED"})
    void refusesAVehicleInAStateThatDoesNotAllowATicket(VehicleState state) { // AC6, BR5
        setState(bus, state);

        open(bus, "Flat tyre", null, "HIGH").then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", equalTo("Only an available, reserved or under-maintenance vehicle can get a "
                    + "maintenance ticket; this vehicle is " + state + "."));

        assertThat(tickets.count()).isZero();
        assertThat(stateOf(bus)).isEqualTo(state);
    }

    // ----- AC7: a vehicle of another company (BR3) -----

    @Test
    void refusesAVehicleOfAnotherCompany() { // AC7, BR3
        Hub hubB = hubs.save(TestData.hub(companyB, null));
        Vehicle theirs = vehicle(companyB, hubB, "PRT-01", VehicleState.AVAILABLE);

        open(theirs, "Flat tyre", null, "HIGH").then().statusCode(403).contentType(PROBLEM_JSON);

        assertThat(tickets.count()).isZero();
        assertThat(stateOf(theirs)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void aVehicleThatDoesNotExistIsNotFound() {
        Map<String, Object> body = Map.of("vehicleId", UUID.randomUUID().toString(), "title", "Flat tyre",
                "priority", "HIGH");

        post(body).then().statusCode(404).contentType(PROBLEM_JSON);

        assertThat(tickets.count()).isZero();
    }

    // ----- AC8: missing required fields -----

    @Test
    void refusesATicketWithoutATitle() { // AC8
        Map<String, Object> body = new HashMap<>(Map.of("vehicleId", bus.getId().toString(), "priority", "HIGH"));

        post(body).then().statusCode(400).contentType(PROBLEM_JSON).body("errors", hasKey("title"));

        assertNothingChanged();
    }

    @Test
    void refusesABlankTitle() { // AC8
        open(bus, "   ", null, "HIGH").then().statusCode(400).body("errors", hasKey("title"));

        assertNothingChanged();
    }

    @Test
    void refusesATicketWithoutAPriority() { // AC8
        Map<String, Object> body = new HashMap<>(Map.of("vehicleId", bus.getId().toString(), "title", "Flat tyre"));

        post(body).then().statusCode(400).contentType(PROBLEM_JSON).body("errors", hasKey("priority"));

        assertNothingChanged();
    }

    @Test
    void refusesAPriorityThePlatformDoesNotHave() { // AC8: only HIGH, MEDIUM and LOW (agreed with the PO)
        open(bus, "Flat tyre", null, "CRITICAL").then().statusCode(400).contentType(PROBLEM_JSON)
            .body("errors", hasKey("priority"));

        assertNothingChanged();
    }

    @Test
    void refusesATicketWithoutAVehicle() {
        post(Map.of("title", "Flat tyre", "priority", "HIGH")).then().statusCode(400)
            .body("errors", hasKey("vehicleId"));

        assertThat(tickets.count()).isZero();
    }

    @Test
    void acceptsADescriptionOf2000CharactersAndRefusesALongerOne() { // agreed with the PO
        open(bus, "Long report", "x".repeat(2001), "LOW").then().statusCode(400)
            .body("errors", hasKey("description"));
        assertNothingChanged();

        open(bus, "Long report", "x".repeat(2000), "LOW").then().statusCode(201);
        assertThat(onlyTicket().getDescription()).hasSize(2000);
    }

    @Test
    void refusesATitleLongerThan255Characters() {
        open(bus, "x".repeat(256), null, "LOW").then().statusCode(400).body("errors", hasKey("title"));

        assertNothingChanged();
    }

    // ----- The company's list of tickets -----

    @Test
    void listsOnlyTheOpenTicketsOfTheOperatorsCompanyByDeadline() { // AC1, BR3
        Vehicle tram = vehicle(companyA, hubA, "TRM-01", VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket low = ticket(tram, MaintenanceTicketState.OPEN, Instant.parse("2026-12-03T09:00:00Z"));
        MaintenanceTicket assigned = ticket(tram, MaintenanceTicketState.ASSIGNED,
                Instant.parse("2026-12-01T12:00:00Z"));
        MaintenanceTicket inProgress = ticket(tram, MaintenanceTicketState.IN_PROGRESS,
                Instant.parse("2026-12-02T09:00:00Z"));
        ticket(tram, MaintenanceTicketState.CLOSED, Instant.parse("2026-12-01T11:00:00Z"));
        ticket(tram, MaintenanceTicketState.CANCELLED, Instant.parse("2026-12-01T11:00:00Z"));
        Hub hubB = hubs.save(TestData.hub(companyB, null));
        ticket(vehicle(companyB, hubB, "PRT-01", VehicleState.UNDER_MAINTENANCE), MaintenanceTicketState.OPEN,
                Instant.parse("2026-12-01T11:00:00Z"));

        given().when().get(TICKETS).then().statusCode(200)
            .body("id", contains(assigned.getId().toString(), inProgress.getId().toString(), low.getId().toString()))
            .body("state", contains("ASSIGNED", "IN_PROGRESS", "OPEN"));
    }

    @Test
    void filtersTheListByState() { // agreed with the PO
        Vehicle tram = vehicle(companyA, hubA, "TRM-01", VehicleState.UNDER_MAINTENANCE);
        ticket(tram, MaintenanceTicketState.OPEN, Instant.parse("2026-12-01T12:00:00Z"));
        MaintenanceTicket assigned = ticket(tram, MaintenanceTicketState.ASSIGNED,
                Instant.parse("2026-12-01T13:00:00Z"));

        given().queryParam("state", "ASSIGNED").when().get(TICKETS).then().statusCode(200)
            .body("id", contains(assigned.getId().toString()));
    }

    @Test
    void refusesAFilterWithAStateThePlatformDoesNotHave() {
        given().queryParam("state", "LOST").when().get(TICKETS).then().statusCode(400);
    }

    @Test
    void flagsTheTicketsPastTheirDeadline() { // agreed with the PO; on time exactly at the deadline (BR30)
        Vehicle tram = vehicle(companyA, hubA, "TRM-01", VehicleState.UNDER_MAINTENANCE);
        ticket(tram, MaintenanceTicketState.OPEN, NOW.minusSeconds(1));
        ticket(tram, MaintenanceTicketState.OPEN, NOW);
        ticket(tram, MaintenanceTicketState.OPEN, NOW.plusSeconds(3600));

        given().when().get(TICKETS).then().statusCode(200)
            .body("overdue", contains(true, false, false));
    }

    // ----- SCRUM-67 AC1: close a repaired ticket -----

    @Test
    void closesARepairedTicketAndMakesTheVehicleAvailable() { // AC1, BR30
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket ticket = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW.plusSeconds(3600));

        close(ticket, "REPAIRED").then().statusCode(200)
            .body("id", equalTo(ticket.getId().toString()))
            .body("state", equalTo("CLOSED"))
            .body("closedAt", equalTo("2026-12-01T10:00:00Z"))
            .body("slaMet", equalTo(true))
            .body("outcome", equalTo("REPAIRED"))
            .body("vehicleState", equalTo("AVAILABLE"))
            .body("overdue", equalTo(false));

        MaintenanceTicket saved = tickets.findById(ticket.getId()).orElseThrow();
        assertThat(stateOf(saved)).isEqualTo(MaintenanceTicketState.CLOSED);
        assertThat(saved.getClosedAt()).isEqualTo(NOW);
        assertThat(saved.getSlaMet()).isTrue();
        assertThat(saved.getOutcome()).isEqualTo(MaintenanceOutcome.REPAIRED);
        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
    }

    // ----- SCRUM-67 AC2, AC3: SLA met exactly at the deadline, breached one second after (BR30) -----

    @ParameterizedTest(name = "deadline {0} -> SLA met {1}")
    @CsvSource({
        "2026-12-01T10:00:00Z, true",  // AC2: closed exactly at the deadline
        "2026-12-01T09:59:59Z, false", // AC3: closed one second after it
    })
    void recordsWhetherTheSlaWasMet(Instant deadline, boolean met) { // AC2, AC3, BR30
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket ticket = ticket(bus, MaintenanceTicketState.IN_PROGRESS, deadline);

        close(ticket, "REPAIRED").then().statusCode(200)
            .body("state", equalTo("CLOSED"))
            .body("slaMet", equalTo(met));

        assertThat(tickets.findById(ticket.getId()).orElseThrow().getSlaMet()).isEqualTo(met);
    }

    // ----- SCRUM-67 AC4: a vehicle with another open ticket stays under maintenance -----

    @Test
    void theVehicleLeavesMaintenanceWithItsLastOpenTicket() { // AC4, BR30
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket first = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW.plusSeconds(3600));
        MaintenanceTicket second = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW.plusSeconds(7200));

        close(first, "REPAIRED").then().statusCode(200)
            .body("state", equalTo("CLOSED"))
            .body("vehicleState", equalTo("UNDER_MAINTENANCE"));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);

        close(second, "REPAIRED").then().statusCode(200).body("vehicleState", equalTo("AVAILABLE"));
        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
    }

    // ----- SCRUM-67 AC5: close as not repairable -----

    @Test
    void closingAsNotRepairableRetiresTheVehicleAndClosesItsOtherTickets() { // AC5, BR5
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket ticket = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW.plusSeconds(3600));
        MaintenanceTicket other = ticket(bus, MaintenanceTicketState.OPEN, NOW.plusSeconds(7200));

        close(ticket, "NOT_REPAIRABLE").then().statusCode(200)
            .body("state", equalTo("CLOSED"))
            .body("closedAt", equalTo("2026-12-01T10:00:00Z"))
            .body("outcome", equalTo("NOT_REPAIRABLE"))
            .body("vehicleState", equalTo("RETIRED"));

        assertThat(stateOf(bus)).isEqualTo(VehicleState.RETIRED);
        assertThat(vehicles.findById(bus.getId()).orElseThrow().isRepairable()).isFalse();
        MaintenanceTicket closedToo = tickets.findById(other.getId()).orElseThrow();
        assertThat(stateOf(closedToo)).isEqualTo(MaintenanceTicketState.CLOSED);
        assertThat(closedToo.getClosedAt()).isEqualTo(NOW);
        assertThat(closedToo.getOutcome()).isEqualTo(MaintenanceOutcome.NOT_REPAIRABLE);
    }

    @Test
    void aRetiredVehicleCanNoLongerBeActivatedNorGetATicket() { // AC5: it can't be activated, booked or rented
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        close(ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW), "NOT_REPAIRABLE").then().statusCode(200);

        given().contentType(ContentType.JSON).body(Map.of("state", "AVAILABLE"))
            .when().put("/api/v1/vehicles/" + bus.getId() + "/state")
            .then().statusCode(422).body("detail", equalTo("A retired vehicle can't change state."));
        open(bus, "Flat tyre", null, "HIGH").then().statusCode(422);
        assertThat(stateOf(bus)).isEqualTo(VehicleState.RETIRED);
    }

    // ----- SCRUM-67 AC6, AC7: only a ticket in progress closes -----

    @ParameterizedTest
    @EnumSource(value = MaintenanceTicketState.class, names = {"OPEN", "ASSIGNED"})
    void refusesToCloseATicketThatIsNotInProgress(MaintenanceTicketState state) { // AC6
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket ticket = ticket(bus, state, NOW);

        close(ticket, "REPAIRED").then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", equalTo("Only a ticket in progress can be closed; this ticket is " + state + "."));

        MaintenanceTicket saved = tickets.findById(ticket.getId()).orElseThrow();
        assertThat(stateOf(saved)).isEqualTo(state);
        assertThat(saved.getClosedAt()).isNull();
        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    @ParameterizedTest
    @EnumSource(value = MaintenanceTicketState.class, names = {"CLOSED", "CANCELLED"})
    void refusesToCloseATicketAlreadyClosedOrCancelled(MaintenanceTicketState state) { // AC7
        MaintenanceTicket ticket = ticket(bus, state, NOW);
        Instant closedAt = state == MaintenanceTicketState.CLOSED ? NOW.minusSeconds(7200) : null;
        Boolean slaMet = state == MaintenanceTicketState.CLOSED ? Boolean.TRUE : null;
        ticket.setClosedAt(closedAt);
        ticket.setSlaMet(slaMet);
        tickets.save(ticket);

        close(ticket, "NOT_REPAIRABLE").then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", equalTo("The ticket is " + state + ", so it can't change state."));

        MaintenanceTicket saved = tickets.findById(ticket.getId()).orElseThrow();
        assertThat(stateOf(saved)).isEqualTo(state);
        assertThat(saved.getClosedAt()).isEqualTo(closedAt);
        assertThat(saved.getSlaMet()).isEqualTo(slaMet);
        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void refusesToCloseWithoutSayingWhetherTheVehicleWasRepaired() {
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket ticket = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW);

        changeState(ticket, Map.of("state", "CLOSED")).then().statusCode(422)
            .body("detail", equalTo("Say whether the vehicle was repaired to close the ticket."));

        assertThat(stateOf(tickets.findById(ticket.getId()).orElseThrow()))
            .isEqualTo(MaintenanceTicketState.IN_PROGRESS);
    }

    @Test
    void refusesAStateOrOutcomeThePlatformDoesNotHave() {
        MaintenanceTicket ticket = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW);

        changeState(ticket, Map.of()).then().statusCode(400).body("errors", hasKey("state"));
        changeState(ticket, Map.of("state", "FIXED")).then().statusCode(400).body("errors", hasKey("state"));
        changeState(ticket, Map.of("state", "CLOSED", "outcome", "MAYBE")).then().statusCode(400)
            .body("errors", hasKey("outcome"));

        assertThat(stateOf(tickets.findById(ticket.getId()).orElseThrow()))
            .isEqualTo(MaintenanceTicketState.IN_PROGRESS);
    }

    // ----- SCRUM-67 AC8: another company's ticket (BR3) -----

    @Test
    void refusesToChangeAnotherCompanysTicket() { // AC8, BR3
        Hub hubB = hubs.save(TestData.hub(companyB, null));
        Vehicle theirs = vehicle(companyB, hubB, "PRT-01", VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket ticket = ticket(theirs, MaintenanceTicketState.IN_PROGRESS, NOW);

        close(ticket, "REPAIRED").then().statusCode(403).contentType(PROBLEM_JSON);

        MaintenanceTicket saved = tickets.findById(ticket.getId()).orElseThrow();
        assertThat(stateOf(saved)).isEqualTo(MaintenanceTicketState.IN_PROGRESS);
        assertThat(saved.getClosedAt()).isNull();
        assertThat(stateOf(theirs)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    @Test
    void aTicketThatDoesNotExistIsNotFound() {
        given().contentType(ContentType.JSON).body(Map.of("state", "ASSIGNED"))
            .when().put(TICKETS + "/" + UUID.randomUUID() + "/state")
            .then().statusCode(404).contentType(PROBLEM_JSON);
    }

    // ----- SCRUM-67 AC9: a closed ticket leaves the open list; the fleet shows the vehicle's new state -----

    @Test
    void aClosedTicketLeavesTheOpenListAndShowsItsResultAmongTheClosedOnes() { // AC9
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket ticket = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW.minusSeconds(1));
        given().when().get(TICKETS).then().statusCode(200).body("id", contains(ticket.getId().toString()));

        close(ticket, "REPAIRED").then().statusCode(200);

        given().when().get(TICKETS).then().statusCode(200).body("$", empty());
        given().queryParam("state", "CLOSED").when().get(TICKETS).then().statusCode(200)
            .body("id", contains(ticket.getId().toString()))
            .body("slaMet", contains(false))
            .body("overdue", contains(false));
        given().when().get("/api/v1/vehicles/" + bus.getId()).then().statusCode(200)
            .body("state", equalTo("AVAILABLE"));
    }

    // ----- SCRUM-67: the lifecycle before closing (the PO's diagram) -----

    @Test
    void assignsUnassignsAndStartsTheRepair() {
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket ticket = ticket(bus, MaintenanceTicketState.OPEN, NOW);

        changeState(ticket, Map.of("state", "ASSIGNED")).then().statusCode(200).body("state", equalTo("ASSIGNED"));
        changeState(ticket, Map.of("state", "OPEN")).then().statusCode(200).body("state", equalTo("OPEN"));
        changeState(ticket, Map.of("state", "IN_PROGRESS")).then().statusCode(422)
            .body("detail", equalTo("Only an assigned ticket can be started; this ticket is OPEN."));
        changeState(ticket, Map.of("state", "ASSIGNED")).then().statusCode(200);
        changeState(ticket, Map.of("state", "IN_PROGRESS")).then().statusCode(200)
            .body("state", equalTo("IN_PROGRESS"))
            .body("closedAt", nullValue())
            .body("slaMet", nullValue());

        assertThat(stateOf(tickets.findById(ticket.getId()).orElseThrow()))
            .isEqualTo(MaintenanceTicketState.IN_PROGRESS);
        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    @ParameterizedTest
    @EnumSource(value = MaintenanceTicketState.class, names = {"OPEN", "ASSIGNED"})
    void cancellingTheLastOpenTicketMakesTheVehicleAvailable(MaintenanceTicketState state) { // agreed with the PO
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket ticket = ticket(bus, state, NOW);

        changeState(ticket, Map.of("state", "CANCELLED")).then().statusCode(200)
            .body("state", equalTo("CANCELLED"))
            .body("closedAt", nullValue())
            .body("vehicleState", equalTo("AVAILABLE"));

        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void cancellingATicketKeepsTheVehicleUnderMaintenanceWhileAnotherIsOpen() {
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket duplicate = ticket(bus, MaintenanceTicketState.OPEN, NOW);
        ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW);

        changeState(duplicate, Map.of("state", "CANCELLED")).then().statusCode(200)
            .body("vehicleState", equalTo("UNDER_MAINTENANCE"));

        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    @Test
    void refusesToCancelATicketInProgress() { // the PO's diagram: only OPEN or ASSIGNED
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket ticket = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW);

        changeState(ticket, Map.of("state", "CANCELLED")).then().statusCode(422)
            .body("detail", equalTo("Only an open or assigned ticket can be cancelled; this ticket is IN_PROGRESS."));

        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    // ----- Review: a ticket and a concurrent change of the same vehicle or trip lock in one order -----

    /** Opening a ticket locks the vehicle's trips before the vehicle, as an assignment does: no deadlock, no 500. */
    @Test
    void aTicketAndAReassignmentAtTheSameTimeBothSucceed() throws Exception {
        Driver ana = driver(companyA);
        setState(bus, VehicleState.RESERVED);
        Trip sunset = trip("Ria at sunset", Instant.parse("2026-12-02T16:00:00Z"),
                Instant.parse("2026-12-02T17:30:00Z"), TripState.SCHEDULED, bus, ana);
        Vehicle tram = vehicle(companyA, hubA, "TRM-01", VehicleState.AVAILABLE);

        List<Integer> statuses = atTheSameTime(
            () -> open(bus, "Flat tyre", null, "HIGH").statusCode(),
            () -> given().contentType(ContentType.JSON).body(Map.of("vehicleId", tram.getId().toString()))
                .when().put("/api/v1/company/trips/" + sunset.getId() + "/assignment").statusCode());

        assertThat(statuses).containsExactly(201, 200);
        assertThat(trips.findById(sunset.getId()).orElseThrow().getVehicle().getId()).isEqualTo(tram.getId());
        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    /**
     * Closing the vehicle's last ticket locks the vehicle, then the ticket, before it checks the other tickets
     * (SCRUM-67; "Back in service" by hand is gone): a ticket opened at the same time keeps the vehicle in maintenance.
     */
    @Test
    void aTicketAndClosingTheLastOneAtTheSameTimeLeaveTheVehicleInMaintenance() throws Exception {
        setState(bus, VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket last = ticket(bus, MaintenanceTicketState.IN_PROGRESS, NOW.plusSeconds(3600));

        List<Integer> statuses = atTheSameTime(
            () -> open(bus, "Flat tyre", null, "HIGH").statusCode(),
            () -> close(last, "REPAIRED").statusCode());

        assertThat(statuses).containsExactly(201, 200);
        assertThat(stateOf(tickets.findById(last.getId()).orElseThrow())).isEqualTo(MaintenanceTicketState.CLOSED);
        assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
        assertNoOpenTicketOutsideMaintenance();
    }

    /**
     * Closing a ticket as not repairable closes the vehicle's other open tickets; a change to one of them at the same
     * time waits for the vehicle like the closing does, so the two never deadlock: either the change comes first and
     * the closing then closes that ticket too, or the closing comes first and the change finds it closed.
     */
    @Test
    void closingAsNotRepairableAndChangingAnotherTicketAtTheSameTimeNeverDeadlock() throws Exception {
        for (int round = 0; round < 5; round++) {
            Vehicle van = vehicle(companyA, hubA, "VAN-0" + round, VehicleState.UNDER_MAINTENANCE);
            MaintenanceTicket broken = ticket(van, MaintenanceTicketState.IN_PROGRESS, NOW.plusSeconds(3600));
            MaintenanceTicket other = ticket(van, MaintenanceTicketState.OPEN, NOW.plusSeconds(7200));

            List<Integer> statuses = atTheSameTime(
                () -> close(broken, "NOT_REPAIRABLE").statusCode(),
                () -> changeState(other, Map.of("state", "ASSIGNED")).statusCode());

            assertThat(statuses).isIn(List.of(200, 200), List.of(200, 422));
            assertThat(stateOf(van)).isEqualTo(VehicleState.RETIRED);
            assertThat(stateOf(tickets.findById(other.getId()).orElseThrow())).isEqualTo(MaintenanceTicketState.CLOSED);
        }
    }

    /** Deactivating locks the vehicle too: it never ends INACTIVE with an open ticket. */
    @Test
    void aTicketAndADeactivationAtTheSameTimeNeverLeaveAnInactiveVehicleWithAnOpenTicket() throws Exception {
        List<Integer> statuses = atTheSameTime(
            () -> open(bus, "Flat tyre", null, "HIGH").statusCode(),
            () -> changeVehicleState(bus, "INACTIVE"));

        // One of them wins; the other sees the new state and is refused
        assertThat(statuses).isIn(List.of(201, 422), List.of(422, 200));
        assertThat(stateOf(bus)).isIn(VehicleState.UNDER_MAINTENANCE, VehicleState.INACTIVE);
        assertNoOpenTicketOutsideMaintenance();
    }

    // ----- Only operators -----

    @Test
    void onlyOperatorsOpenAndListTickets() {
        currentUser.logInAsTourist(UUID.randomUUID());

        open(bus, "Flat tyre", null, "HIGH").then().statusCode(403);
        given().when().get(TICKETS).then().statusCode(403);
        given().contentType(ContentType.JSON).body(Map.of("state", "ASSIGNED"))
            .when().put(TICKETS + "/" + UUID.randomUUID() + "/state").then().statusCode(403);

        assertNothingChanged();
    }

    @Test
    void refusesARequestWithoutALoggedInUser() {
        currentUser.logOut();

        open(bus, "Flat tyre", null, "HIGH").then().statusCode(401).contentType(PROBLEM_JSON);
        given().when().get(TICKETS).then().statusCode(401);
        given().contentType(ContentType.JSON).body(Map.of("state", "ASSIGNED"))
            .when().put(TICKETS + "/" + UUID.randomUUID() + "/state").then().statusCode(401);

        assertNothingChanged();
    }

    private static Response open(Vehicle vehicle, String title, String description, String priority) {
        Map<String, Object> body = new HashMap<>();
        body.put("vehicleId", vehicle.getId().toString());
        body.put("title", title);
        body.put("description", description);
        body.put("priority", priority);
        return post(body);
    }

    private static Response close(MaintenanceTicket ticket, String outcome) {
        return changeState(ticket, Map.of("state", "CLOSED", "outcome", outcome));
    }

    private static Response changeState(MaintenanceTicket ticket, Map<String, ?> body) {
        return given().contentType(ContentType.JSON).body(body).when().put(TICKETS + "/" + ticket.getId() + "/state");
    }

    private static int changeVehicleState(Vehicle vehicle, String state) {
        return given().contentType(ContentType.JSON).body(Map.of("state", state))
            .when().put("/api/v1/vehicles/" + vehicle.getId() + "/state").statusCode();
    }

    /** Both requests are sent at once, from two threads; the HTTP status of each, in the order given. */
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

    /** A vehicle with an open ticket is always under maintenance (SCRUM-66). */
    private void assertNoOpenTicketOutsideMaintenance() {
        boolean open = tickets.findAll().stream()
            .anyMatch(ticket -> stateOf(ticket) == MaintenanceTicketState.OPEN);
        if (open) {
            assertThat(stateOf(bus)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
        }
    }

    private static Response post(Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().post(TICKETS);
    }

    private void assertNothingChanged() {
        assertThat(tickets.count()).isZero();
        assertThat(stateOf(bus)).isEqualTo(VehicleState.AVAILABLE);
    }

    private MaintenanceTicket onlyTicket() {
        List<MaintenanceTicket> all = tickets.findAll();
        assertThat(all).hasSize(1);
        return all.getFirst();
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
        driver.setFname("Ana");
        driver.setLname("Sample");
        driver.setLicenceCategories(EnumSet.of(LicenceCategory.D));
        return drivers.save(driver);
    }

    private void setState(Vehicle vehicle, VehicleState state) {
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        vehicles.save(vehicle);
    }

    private VehicleState stateOf(Vehicle vehicle) {
        Vehicle saved = vehicles.findById(vehicle.getId()).orElseThrow();
        return vehicleStatuses.findById(saved.getStatus().getId()).orElseThrow().getStatus();
    }

    private MaintenanceTicketState stateOf(MaintenanceTicket ticket) {
        MaintenanceTicket saved = tickets.findById(ticket.getId()).orElseThrow();
        return ticketStatuses.findById(saved.getStatus().getId()).orElseThrow().getStatus();
    }
}
