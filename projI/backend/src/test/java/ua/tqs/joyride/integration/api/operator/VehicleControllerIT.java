package ua.tqs.joyride.integration.api.operator;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.support.TestCurrentUserConfiguration;
import ua.tqs.joyride.support.TestCurrentUserProvider;

/**
 * REST API of the fleet and of vehicle state changes (SCRUM-51): /api/v1/vehicles, scoped to the operator's
 * company.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class})
class VehicleControllerIT {

    private static final String VEHICLES = "/api/v1/vehicles";
    private static final String PROBLEM_JSON = "application/problem+json";

    @LocalServerPort
    private int port;

    @Autowired
    private TestCurrentUserProvider currentUser;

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
    private MaintenanceTicketRepository tickets;

    @Autowired
    private MaintenanceTicketStatusRepository ticketStatuses;

    private Company companyA;
    private Company companyB;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.requestSpecification = new RequestSpecBuilder()
            .addHeader("Authorization", "Bearer " + TestCurrentUserProvider.BEARER_TOKEN).build();
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        currentUser.logInAsOperatorOf(companyA.getId());
    }

    @AfterEach
    void tearDown() {
        RestAssured.reset();
        currentUser.logOut();
        tickets.deleteAllInBatch();
        vehicles.deleteAllInBatch();
        hubs.deleteAllInBatch();
        companies.deleteAllInBatch();
    }

    @Test
    void listsTheFleetOfTheOperatorsCompanyWithEachState() {
        Vehicle kart = vehicle(companyA, "VH-0002", VehicleState.AVAILABLE);
        Vehicle tuktuk = vehicle(companyA, "VH-0001", VehicleState.INACTIVE);
        vehicle(companyB, "VH-0000", VehicleState.AVAILABLE);

        given().when().get(VEHICLES)
            .then().statusCode(200)
                .body("id", contains(tuktuk.getId().toString(), kart.getId().toString()))
                .body("code", contains("VH-0001", "VH-0002"))
                .body("state", contains("INACTIVE", "AVAILABLE"))
                .body("type", contains("KART", "KART"))
                .body("repairable", contains(true, true));
    }

    @Test
    void showsAVehicleOfTheOperatorsCompany() {
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.AVAILABLE);

        given().when().get(VEHICLES + "/" + vehicle.getId())
            .then().statusCode(200)
                .body("id", equalTo(vehicle.getId().toString()))
                .body("code", equalTo("VH-0001"))
                .body("state", equalTo("AVAILABLE"))
                .body("energyLevel", equalTo(87.5f));
    }

    @Test
    void activatesAVehicleAndTheNewStateAppearsInTheFleet() { // AC1
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.INACTIVE);

        changeState(vehicle, "AVAILABLE")
            .then().statusCode(200).body("id", equalTo(vehicle.getId().toString())).body("state", equalTo("AVAILABLE"));

        given().when().get(VEHICLES)
            .then().statusCode(200).body("state", contains("AVAILABLE"));
        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void deactivatesAnAvailableVehicle() { // AC2
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.AVAILABLE);

        changeState(vehicle, "INACTIVE")
            .then().statusCode(200).body("state", equalTo("INACTIVE"));

        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.INACTIVE);
    }

    @Test
    void refusesToDeactivateAReservedVehicleWithAMessage() { // AC3
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.RESERVED);

        changeState(vehicle, "INACTIVE")
            .then().statusCode(422).contentType(PROBLEM_JSON)
                .body("detail", equalTo("Only an available vehicle can be deactivated; this vehicle is RESERVED."));

        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    void returnsAVehicleFromMaintenanceWhenItsTicketsAreClosed() { // AC6
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.UNDER_MAINTENANCE);
        ticket(vehicle, MaintenanceTicketState.CLOSED);

        changeState(vehicle, "AVAILABLE")
            .then().statusCode(200).body("state", equalTo("AVAILABLE"));
    }

    @Test
    void refusesToReturnAVehicleWithAnOpenTicket() { // AC7
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.UNDER_MAINTENANCE);
        ticket(vehicle, MaintenanceTicketState.ASSIGNED);

        changeState(vehicle, "AVAILABLE")
            .then().statusCode(422).contentType(PROBLEM_JSON)
                .body("detail", equalTo("The vehicle still has an open maintenance ticket, so it stays in maintenance."));

        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    @Test
    void retiresAVehicleInMaintenanceThatIsNotRepairable() { // AC8
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.UNDER_MAINTENANCE);
        vehicle.setRepairable(false);
        vehicles.save(vehicle);

        changeState(vehicle, "RETIRED")
            .then().statusCode(200).body("state", equalTo("RETIRED")).body("repairable", equalTo(false));
    }

    @Test
    void refusesToChangeARetiredVehicle() { // AC9
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.RETIRED);

        changeState(vehicle, "AVAILABLE")
            .then().statusCode(422).body("detail", equalTo("A retired vehicle can't change state."));

        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.RETIRED);
    }

    @Test
    void refusesToSetReservedByHand() { // AC10
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.AVAILABLE);

        changeState(vehicle, "RESERVED")
            .then().statusCode(422)
                .body("detail", equalTo("Only bookings, trips and rentals set the RESERVED and IN_USE states."));

        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void refusesToPutAVehicleIntoMaintenanceByHand() { // AC4, AC5 changed by SCRUM-66: only a ticket does it
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.AVAILABLE);

        changeState(vehicle, "UNDER_MAINTENANCE")
            .then().statusCode(422).contentType(PROBLEM_JSON)
                .body("detail", equalTo("Only opening a maintenance ticket puts a vehicle into maintenance."));

        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void refusesToChangeAVehicleOfAnotherCompany() { // AC12
        Vehicle theirs = vehicle(companyB, "VH-0001", VehicleState.AVAILABLE);

        changeState(theirs, "INACTIVE")
            .then().statusCode(403).contentType(PROBLEM_JSON);

        assertThat(stateOf(theirs)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void refusesToShowAVehicleOfAnotherCompany() {
        Vehicle theirs = vehicle(companyB, "VH-0001", VehicleState.AVAILABLE);

        given().when().get(VEHICLES + "/" + theirs.getId())
            .then().statusCode(403).contentType(PROBLEM_JSON);
    }

    @Test
    void aVehicleThatDoesNotExistIsNotFound() {
        given().contentType(ContentType.JSON).body("{\"state\": \"INACTIVE\"}")
            .when().put(VEHICLES + "/" + UUID.randomUUID() + "/state")
            .then().statusCode(404).contentType(PROBLEM_JSON);
    }

    @Test
    void refusesARequestWithoutAState() {
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.AVAILABLE);

        given().contentType(ContentType.JSON).body("{}")
            .when().put(VEHICLES + "/" + vehicle.getId() + "/state")
            .then().statusCode(400).contentType(PROBLEM_JSON).body("errors", hasKey("state"));
    }

    @Test
    void refusesAStateThatDoesNotExist() {
        Vehicle vehicle = vehicle(companyA, "VH-0001", VehicleState.AVAILABLE);

        changeState(vehicle, "FLYING")
            .then().statusCode(400).contentType(PROBLEM_JSON);

        assertThat(stateOf(vehicle)).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    void refusesARequestWithoutALoggedInUser() {
        currentUser.logOut();

        given().when().get(VEHICLES)
            .then().statusCode(401).contentType(PROBLEM_JSON);
    }

    private Response changeState(Vehicle vehicle, String state) {
        return given().contentType(ContentType.JSON).body("{\"state\": \"" + state + "\"}")
            .when().put(VEHICLES + "/" + vehicle.getId() + "/state");
    }

    private Vehicle vehicle(Company company, String code, VehicleState state) {
        Vehicle vehicle = TestData.vehicle(company, null);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.KART).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        return vehicles.save(vehicle);
    }

    private void ticket(Vehicle vehicle, MaintenanceTicketState state) {
        MaintenanceTicket ticket = new MaintenanceTicket();
        ticket.setVehicle(vehicle);
        ticket.setCompany(vehicle.getCompany());
        ticket.setTitle("Synthetic problem");
        ticket.setPriority(MaintenancePriority.HIGH); // SCRUM-66: every ticket has a priority and an SLA deadline
        ticket.setOpenedAt(TestData.NOW);
        ticket.setSlaDeadline(TestData.NOW.plusSeconds(4 * 3600L));
        ticket.setStatus(ticketStatuses.findByStatus(state).orElseThrow());
        tickets.save(ticket);
    }

    private VehicleState stateOf(Vehicle vehicle) {
        return vehicleStatuses.findById(vehicles.findById(vehicle.getId()).orElseThrow().getStatus().getId())
            .orElseThrow().getStatus();
    }
}
