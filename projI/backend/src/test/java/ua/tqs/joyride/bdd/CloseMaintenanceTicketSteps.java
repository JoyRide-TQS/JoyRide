package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static ua.tqs.joyride.bdd.HttpAssertions.assertStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.support.MutableClock;

/**
 * Steps of close_maintenance_ticket.feature (SCRUM-67). They drive the REST API, like the web UI does; "the vehicle
 * stays ..." is checked by {@link VehicleSteps}, which tracks the vehicle created here, and "the request is refused" by
 * {@link CommonSteps}.
 */
public class CloseMaintenanceTicketSteps {

    private static final String TICKETS = "/api/v1/maintenance-tickets";

    private final CommonSteps common;
    private final VehicleSteps vehicleSteps;
    private final MutableClock clock;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final VehicleStatusRepository vehicleStatuses;
    private final VehicleTypeRepository vehicleTypes;
    private final TripRepository trips;
    private final TripStatusRepository tripStatuses;
    private final MaintenanceTicketRepository tickets;
    private final MaintenanceTicketStatusRepository ticketStatuses;

    private Vehicle vehicle;
    private VehicleState initialVehicleState;
    private MaintenanceTicket ticket;
    private MaintenanceTicketState initialTicketState;
    private Instant initialClosedAt;
    private Boolean initialSlaMet;
    private final List<MaintenanceTicket> vehicleTickets = new ArrayList<>();
    private Instant closedAt;

    @SuppressWarnings("java:S107") // one repository per table the scenarios set up
    public CloseMaintenanceTicketSteps(CommonSteps common, VehicleSteps vehicleSteps, MutableClock clock,
            HubRepository hubs, VehicleRepository vehicles, VehicleStatusRepository vehicleStatuses,
            VehicleTypeRepository vehicleTypes, TripRepository trips, TripStatusRepository tripStatuses,
            MaintenanceTicketRepository tickets, MaintenanceTicketStatusRepository ticketStatuses) {
        this.common = common;
        this.vehicleSteps = vehicleSteps;
        this.clock = clock;
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.vehicleStatuses = vehicleStatuses;
        this.vehicleTypes = vehicleTypes;
        this.trips = trips;
        this.tripStatuses = tripStatuses;
        this.tickets = tickets;
        this.ticketStatuses = ticketStatuses;
    }

    @ParameterType("OPEN|ASSIGNED|IN_PROGRESS|CLOSED|CANCELLED")
    public MaintenanceTicketState ticketState(String name) {
        return MaintenanceTicketState.valueOf(name);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Given
    // ---------------------------------------------------------------------------------------------------------------

    @Given("my company has a maintenance ticket in state {ticketState} for a vehicle in state {state}")
    @Given("my company has a ticket in state {ticketState} for a vehicle in state {state}")
    public void myCompanyHasATicketForAVehicleIn(MaintenanceTicketState ticketState, VehicleState vehicleState) {
        vehicle = saveVehicle(common.loggedInCompany(), vehicleState);
        ticket = saveTicket(ticketState, clock.instant().plusSeconds(3600));
    }

    @Given("the vehicle has no other open ticket")
    public void theVehicleHasNoOtherOpenTicket() {
        assertThat(vehicleTickets).containsExactly(ticket);
    }

    @Given("my company has a ticket in state {ticketState}")
    public void myCompanyHasATicketIn(MaintenanceTicketState state) {
        // A vehicle stays in maintenance while it has an open ticket
        boolean open = state != MaintenanceTicketState.CLOSED && state != MaintenanceTicketState.CANCELLED;
        myCompanyHasATicketForAVehicleIn(state, open ? VehicleState.UNDER_MAINTENANCE : VehicleState.AVAILABLE);
        if (state == MaintenanceTicketState.CLOSED) {
            ticket.setClosedAt(clock.instant().minusSeconds(7200));
            ticket.setSlaMet(true);
            ticket = tickets.save(ticket);
        }
        initialClosedAt = ticket.getClosedAt();
        initialSlaMet = ticket.getSlaMet();
    }

    @Given("my company has a ticket in state {ticketState} with an SLA deadline of {int}:{int}")
    public void myCompanyHasATicketWithADeadline(MaintenanceTicketState state, int hour, int minute) {
        vehicle = saveVehicle(common.loggedInCompany(), VehicleState.UNDER_MAINTENANCE);
        ticket = saveTicket(state, todayAt(hour, minute, 0));
    }

    @Given("a vehicle of my company in state {state} has two open tickets")
    public void aVehicleOfMyCompanyHasTwoOpenTickets(VehicleState state) {
        vehicle = saveVehicle(common.loggedInCompany(), state);
        ticket = saveTicket(MaintenanceTicketState.IN_PROGRESS, clock.instant().plusSeconds(3600));
        saveTicket(MaintenanceTicketState.IN_PROGRESS, clock.instant().plusSeconds(7200));
    }

    @Given("{string} has a ticket in state {ticketState}")
    public void companyHasATicketIn(String company, MaintenanceTicketState state) {
        vehicle = saveVehicle(common.company(company), VehicleState.UNDER_MAINTENANCE);
        ticket = saveTicket(state, clock.instant().plusSeconds(3600));
    }

    @Given("my company has a ticket in state {ticketState} shown in the dashboard's open tickets")
    public void myCompanyHasATicketShownInTheOpenTickets(MaintenanceTicketState state) {
        myCompanyHasATicketForAVehicleIn(state, VehicleState.UNDER_MAINTENANCE);
        assertThat(openTicketIds()).contains(ticket.getId().toString());
    }

    @Given("I closed one of the tickets as repaired")
    public void iClosedOneOfTheTickets() {
        iCloseTheTicketAsRepaired();
        assertStatus(common.response(), 200);
    }

    @Given("I marked the ticket as assigned")
    public void iMarkedTheTicketAsAssigned() {
        iMarkTheTicketAsAssigned();
        assertStatus(common.response(), 200);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // When
    // ---------------------------------------------------------------------------------------------------------------

    @When("I close the ticket as repaired")
    @When("I close one of the tickets as repaired")
    @When("I close the ticket")
    @When("I try to close the ticket")
    public void iCloseTheTicketAsRepaired() {
        close(ticket, "REPAIRED");
    }

    @When("I close the last open ticket")
    public void iCloseTheLastOpenTicket() {
        ticket = vehicleTickets.get(1);
        close(ticket, "REPAIRED");
    }

    @When("I close the ticket as not repairable")
    public void iCloseTheTicketAsNotRepairable() {
        close(ticket, "NOT_REPAIRABLE");
    }

    @When("I close the ticket at {int}:{int}:{int}")
    public void iCloseTheTicketAt(int hour, int minute, int second) {
        clock.setInstant(todayAt(hour, minute, second));
        close(ticket, "REPAIRED");
    }

    @When("I try to close {string}'s ticket")
    public void iTryToCloseAnotherCompanysTicket(String company) {
        assertThat(vehicle.getCompany().getId()).isEqualTo(common.company(company).getId());
        close(ticket, "REPAIRED");
    }

    @When("I mark the ticket as assigned")
    public void iMarkTheTicketAsAssigned() {
        changeState(ticket, Map.of("state", "ASSIGNED"));
    }

    @When("I mark the ticket as not assigned")
    public void iMarkTheTicketAsNotAssigned() {
        changeState(ticket, Map.of("state", "OPEN"));
    }

    @When("I start the repair")
    public void iStartTheRepair() {
        changeState(ticket, Map.of("state", "IN_PROGRESS"));
    }

    @When("I cancel the ticket")
    public void iCancelTheTicket() {
        changeState(ticket, Map.of("state", "CANCELLED"));
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Then
    // ---------------------------------------------------------------------------------------------------------------

    @Then("the ticket changes to {ticketState}")
    @Then("that ticket changes to {ticketState}")
    public void theTicketChangesTo(MaintenanceTicketState state) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
        assertThat(common.response().<String>path("state")).isEqualTo(state.name());
        assertThat(stateOf(ticket)).isEqualTo(state);
    }

    @Then("the ticket changes to CLOSED and its closing time is recorded")
    public void theTicketChangesToClosedAndItsClosingTimeIsRecorded() {
        theTicketChangesTo(MaintenanceTicketState.CLOSED);
        assertThat(reload(ticket).getClosedAt()).isEqualTo(closedAt);
        assertThat(Instant.parse(common.response().path("closedAt"))).isEqualTo(closedAt);
    }

    @Then("it is marked as SLA met")
    public void itIsMarkedAsSlaMet() {
        assertThat(common.response().<Boolean>path("slaMet")).isTrue();
        assertThat(reload(ticket).getSlaMet()).isTrue();
    }

    @Then("it is marked as SLA breached")
    public void itIsMarkedAsSlaBreached() {
        assertThat(common.response().<Boolean>path("slaMet")).isFalse();
        assertThat(reload(ticket).getSlaMet()).isFalse();
    }

    @Then("the vehicle changes to {state}")
    public void theVehicleChangesTo(VehicleState state) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
        assertThat(common.response().<String>path("vehicleState")).isEqualTo(state.name());
        assertThat(VehicleSteps.savedStateOf(vehicle, vehicles, vehicleStatuses)).isEqualTo(state);
    }

    @Then("it can no longer be booked, rented or activated")
    public void itCanNoLongerBeBookedRentedOrActivated() {
        // Activated: a retired vehicle can't change state
        Response activation = given().contentType(ContentType.JSON).body(Map.of("state", "AVAILABLE"))
                .when().put("/api/v1/vehicles/" + vehicle.getId() + "/state");
        assertThat(activation.statusCode()).isEqualTo(422);
        // Booked: tourists only book trips with a vehicle, and a retired vehicle can't be assigned to one
        Trip trip = saveTrip();
        Response assignment = given().contentType(ContentType.JSON)
                .body(Map.of("vehicleId", vehicle.getId().toString()))
                .when().put("/api/v1/company/trips/" + trip.getId() + "/assignment");
        assertThat(assignment.statusCode()).isEqualTo(422);
        assertThat(trips.findById(trip.getId()).orElseThrow().getVehicle()).isNull();
        // Rented: rentals don't exist yet (planned); the vehicle stays RETIRED
        assertThat(VehicleSteps.savedStateOf(vehicle, vehicles, vehicleStatuses)).isEqualTo(VehicleState.RETIRED);
    }

    @Then("the ticket and the vehicle stay in their current states")
    @Then("the ticket and the vehicle are unchanged")
    public void theTicketAndTheVehicleStayInTheirCurrentStates() {
        MaintenanceTicket saved = reload(ticket);
        assertThat(stateOf(saved)).isEqualTo(initialTicketState);
        assertThat(saved.getClosedAt()).isEqualTo(ticket.getClosedAt());
        assertThat(VehicleSteps.savedStateOf(vehicle, vehicles, vehicleStatuses)).isEqualTo(initialVehicleState);
    }

    @Then("the ticket's closing time and SLA result are unchanged")
    public void theTicketsClosingTimeAndSlaResultAreUnchanged() {
        MaintenanceTicket saved = reload(ticket);
        assertThat(stateOf(saved)).isEqualTo(initialTicketState);
        assertThat(saved.getClosedAt()).isEqualTo(initialClosedAt);
        assertThat(saved.getSlaMet()).isEqualTo(initialSlaMet);
    }

    @Then("it no longer appears in the open tickets on my dashboard")
    public void itNoLongerAppearsInTheOpenTickets() {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
        assertThat(openTicketIds()).doesNotContain(ticket.getId().toString());
    }

    @Then("the vehicle's new state appears in the fleet status")
    public void theVehiclesNewStateAppearsInTheFleetStatus() {
        List<String> states = given().when().get("/api/v1/vehicles")
                .then().statusCode(200)
                .extract().path("findAll { it.id == '%s' }.state".formatted(vehicle.getId()));
        assertThat(states).containsExactly(VehicleState.AVAILABLE.name());
    }

    private void close(MaintenanceTicket target, String outcome) {
        changeState(target, Map.of("state", "CLOSED", "outcome", outcome));
    }

    private void changeState(MaintenanceTicket target, Map<String, String> body) {
        closedAt = clock.instant();
        common.setResponse(given().contentType(ContentType.JSON).body(body)
                .when().put(TICKETS + "/" + target.getId() + "/state"));
    }

    private List<String> openTicketIds() {
        return given().when().get(TICKETS).then().statusCode(200).extract().path("id");
    }

    /** Today (in the scenario's clock) at this time in Lisbon. */
    private Instant todayAt(int hour, int minute, int second) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), ClockConfig.PLATFORM_ZONE);
        return ZonedDateTime.of(today, LocalTime.of(hour, minute, second), ClockConfig.PLATFORM_ZONE).toInstant();
    }

    private MaintenanceTicket saveTicket(MaintenanceTicketState state, Instant deadline) {
        MaintenanceTicket saved = new MaintenanceTicket();
        saved.setVehicle(vehicle);
        saved.setCompany(vehicle.getCompany());
        saved.setTitle("Synthetic problem");
        saved.setPriority(MaintenancePriority.HIGH);
        saved.setOpenedAt(deadline.minusSeconds(4 * 3600L));
        saved.setSlaDeadline(deadline);
        saved.setStatus(ticketStatuses.findByStatus(state).orElseThrow());
        saved = tickets.save(saved);
        vehicleTickets.add(saved);
        if (vehicleTickets.size() == 1) {
            initialTicketState = state;
        }
        return saved;
    }

    private Vehicle saveVehicle(Company company, VehicleState state) {
        Hub hub = hubs.save(TestData.hub(company, null));
        Vehicle saved = TestData.vehicle(company, hub);
        saved.setCode("MNT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        saved.setType(vehicleTypes.findByType(VehicleCategory.KART).orElseThrow());
        saved.setEnergyLevel(new BigDecimal("80"));
        saved.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        saved = vehicles.save(saved);
        initialVehicleState = state;
        vehicleSteps.track(saved);
        return saved;
    }

    private Trip saveTrip() {
        Trip created = TestData.trip(common.loggedInCompany(), vehicle.getHub(), null);
        created.setTitle("Ria at sunset");
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
                + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setScheduledStart(clock.instant().plusSeconds(24 * 3600L));
        created.setScheduledEnd(clock.instant().plusSeconds(25 * 3600L));
        created.setCapacity(vehicle.getSeatCapacity());
        created.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        return trips.save(created);
    }

    private MaintenanceTicket reload(MaintenanceTicket target) {
        return tickets.findById(target.getId()).orElseThrow();
    }

    private MaintenanceTicketState stateOf(MaintenanceTicket target) {
        MaintenanceTicket saved = reload(target);
        return ticketStatuses.findById(saved.getStatus().getId()).orElseThrow().getStatus();
    }
}
