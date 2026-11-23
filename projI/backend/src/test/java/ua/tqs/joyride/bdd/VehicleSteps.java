package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;

import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;

/**
 * Steps of vehicle_state.feature (SCRUM-51). They drive the REST API, like the web UI will.
 */
public class VehicleSteps {

    private static final String VEHICLES = "/api/v1/vehicles";

    private final CommonSteps common;
    private final VehicleRepository vehicles;
    private final VehicleStatusRepository vehicleStatuses;
    private final MaintenanceTicketRepository tickets;
    private final MaintenanceTicketStatusRepository ticketStatuses;

    private Vehicle vehicle;
    private VehicleState initialState;

    public VehicleSteps(CommonSteps common, VehicleRepository vehicles, VehicleStatusRepository vehicleStatuses,
            MaintenanceTicketRepository tickets, MaintenanceTicketStatusRepository ticketStatuses) {
        this.common = common;
        this.vehicles = vehicles;
        this.vehicleStatuses = vehicleStatuses;
        this.tickets = tickets;
        this.ticketStatuses = ticketStatuses;
    }

    /**
     * The story says MAINTENANCE; the API and the database call it UNDER_MAINTENANCE, as SCRUM-66's scenarios do.
     */
    @ParameterType("INACTIVE|AVAILABLE|RESERVED|IN_USE|UNDER_MAINTENANCE|MAINTENANCE|RETIRED")
    public VehicleState state(String name) {
        return "MAINTENANCE".equals(name) ? VehicleState.UNDER_MAINTENANCE : VehicleState.valueOf(name);
    }

    /**
     * The vehicle the steps of this class check (e.g. "the vehicle stays ..."), when another feature's steps created
     * it, as in maintenance_ticket.feature (SCRUM-66).
     */
    public void track(Vehicle created) {
        vehicle = created;
        initialState = currentState();
    }

    @Given("my company has a vehicle in {state} state")
    public void myCompanyHasAVehicleIn(VehicleState state) {
        vehicle = saveVehicle(common.loggedInCompany(), state, true);
    }

    @Given("my company has a vehicle in {state} state with no open maintenance ticket")
    public void myCompanyHasAVehicleWithNoOpenTicket(VehicleState state) {
        myCompanyHasAVehicleIn(state);
        saveTicket(MaintenanceTicketState.CLOSED);
    }

    @Given("my company has a vehicle in {state} state with an open maintenance ticket")
    public void myCompanyHasAVehicleWithAnOpenTicket(VehicleState state) {
        myCompanyHasAVehicleIn(state);
        saveTicket(MaintenanceTicketState.OPEN);
    }

    @Given("my company has a vehicle in {state} state and marked as not repairable")
    public void myCompanyHasAVehicleNotRepairable(VehicleState state) {
        vehicle = saveVehicle(common.loggedInCompany(), state, false);
    }

    @Given("{string} has a vehicle in {state} state")
    public void companyHasAVehicleIn(String company, VehicleState state) {
        vehicle = saveVehicle(common.company(company), state, true);
    }

    @When("I activate the vehicle")
    public void iActivateTheVehicle() {
        changeStateTo(VehicleState.AVAILABLE);
    }

    @When("I deactivate the vehicle")
    @When("I try to deactivate the vehicle")
    public void iDeactivateTheVehicle() {
        changeStateTo(VehicleState.INACTIVE);
    }

    @When("I retire the vehicle")
    public void iRetireTheVehicle() {
        changeStateTo(VehicleState.RETIRED);
    }

    @When("I change its state to {state}")
    @When("I try to change its state to {state}")
    public void iChangeItsStateTo(VehicleState state) {
        changeStateTo(state);
    }

    @When("I try to change the state of {string}'s vehicle")
    public void iTryToChangeTheStateOfAnotherCompanysVehicle(String company) {
        assertThat(vehicle.getCompany().getId()).isEqualTo(common.company(company).getId());
        changeStateTo(VehicleState.INACTIVE);
    }

    @Then("its state changes to {state}")
    public void itsStateChangesTo(VehicleState state) {
        assertThat(common.response().statusCode()).isEqualTo(200);
        assertThat(common.response().<String>path("state")).isEqualTo(state.name());
        assertThat(currentState()).isEqualTo(state);
    }

    @Then("the new state appears on my fleet dashboard")
    public void theNewStateAppearsOnMyFleetDashboard() {
        String expected = common.response().path("state");
        List<String> states = given().when().get(VEHICLES)
                .then().statusCode(200)
                .extract().path("findAll { it.id == '%s' }.state".formatted(vehicle.getId()));
        assertThat(states).containsExactly(expected);
    }

    @Then("the change is refused with a message explaining why")
    public void theChangeIsRefusedWithAMessageExplainingWhy() {
        assertThat(common.response().statusCode()).isEqualTo(422);
        assertThat(common.response().<String>path("detail")).isNotBlank();
    }

    @Then("the change is refused with a message saying {string}")
    public void theChangeIsRefusedWithAMessageSaying(String message) {
        assertThat(common.response().statusCode()).isEqualTo(422);
        assertThat(common.response().<String>path("detail")).isEqualTo(message);
    }

    @Then("the vehicle keeps its current state")
    public void theVehicleKeepsItsCurrentState() {
        assertThat(currentState()).isEqualTo(initialState);
    }

    @Then("the vehicle stays {state}")
    public void theVehicleStays(VehicleState state) {
        assertThat(currentState()).isEqualTo(state);
    }

    private void changeStateTo(VehicleState state) {
        common.setResponse(given().contentType(ContentType.JSON).body("{\"state\": \"" + state.name() + "\"}")
                .when().put(VEHICLES + "/" + vehicle.getId() + "/state"));
    }

    private Vehicle saveVehicle(Company company, VehicleState state, boolean repairable) {
        Vehicle saved = TestData.vehicle(company, null);
        saved.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        saved.setRepairable(repairable);
        initialState = state;
        return vehicles.save(saved);
    }

    private void saveTicket(MaintenanceTicketState state) {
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

    private VehicleState currentState() {
        Vehicle reloaded = vehicles.findById(vehicle.getId()).orElseThrow();
        return vehicleStatuses.findById(reloaded.getStatus().getId()).orElseThrow().getStatus();
    }
}
