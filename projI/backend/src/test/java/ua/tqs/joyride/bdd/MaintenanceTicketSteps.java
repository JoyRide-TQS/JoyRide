package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.HashMap;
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
 * Steps of maintenance_ticket.feature (SCRUM-66). They drive the REST API, like the web UI does; "the vehicle stays
 * ..." is checked by {@link VehicleSteps}, which tracks the vehicle created here.
 */
public class MaintenanceTicketSteps {

    private static final String TICKETS = "/api/v1/maintenance-tickets";
    private static final String OTHER_COMPANY = "Other Company";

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
    private VehicleState initialState;
    private Trip trip;
    private Instant openedAt;
    private long ticketsBefore;

    @SuppressWarnings("java:S107") // one repository per table the scenarios set up
    public MaintenanceTicketSteps(CommonSteps common, VehicleSteps vehicleSteps, MutableClock clock,
            HubRepository hubs, VehicleRepository vehicles, VehicleStatusRepository vehicleStatuses,
            VehicleTypeRepository vehicleTypes, TripRepository trips, TripStatusRepository tripStatuses, MaintenanceTicketRepository tickets,
            MaintenanceTicketStatusRepository ticketStatuses) {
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

    // ---------------------------------------------------------------------------------------------------------------
    // Given
    // ---------------------------------------------------------------------------------------------------------------

    @Given("my company has a vehicle in the state {state}")
    public void myCompanyHasAVehicleInTheState(VehicleState state) {
        vehicle = saveVehicle(common.loggedInCompany(), state);
    }

    @Given("my company has a vehicle in the state {state} with an open ticket")
    public void myCompanyHasAVehicleWithAnOpenTicket(VehicleState state) {
        myCompanyHasAVehicleInTheState(state);
        MaintenanceTicket ticket = new MaintenanceTicket();
        ticket.setVehicle(vehicle);
        ticket.setCompany(vehicle.getCompany());
        ticket.setTitle("Synthetic problem");
        ticket.setPriority(MaintenancePriority.HIGH);
        ticket.setOpenedAt(clock.instant().minusSeconds(3600));
        ticket.setSlaDeadline(clock.instant().plusSeconds(3 * 3600L));
        ticket.setStatus(ticketStatuses.findByStatus(MaintenanceTicketState.OPEN).orElseThrow());
        tickets.save(ticket);
    }

    @Given("a vehicle belongs to a different company")
    public void aVehicleBelongsToADifferentCompany() {
        vehicle = saveVehicle(common.company(OTHER_COMPANY), VehicleState.AVAILABLE);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // When
    // ---------------------------------------------------------------------------------------------------------------

    @When("I open a maintenance ticket for that vehicle with title, description and priority")
    @When("I open another maintenance ticket for that vehicle")
    @When("I try to open a maintenance ticket for that vehicle")
    public void iOpenAMaintenanceTicketForThatVehicle() {
        open(body("Flat tyre", "Front left tyre is flat", "HIGH"));
    }

    @When("I open a maintenance ticket for that vehicle with priority {word} at {int}:{int}")
    public void iOpenATicketWithPriorityAt(String priority, int hour, int minute) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), ClockConfig.PLATFORM_ZONE);
        clock.setInstant(ZonedDateTime.of(today, LocalTime.of(hour, minute), ClockConfig.PLATFORM_ZONE).toInstant());
        open(body("Flat tyre", null, priority));
    }

    @When("I try to open a maintenance ticket without a title")
    public void iTryToOpenATicketWithoutATitle() {
        Map<String, Object> body = body(null, "Front left tyre is flat", "HIGH");
        body.remove("title");
        open(body);
    }

    @When("I try to open a maintenance ticket without a priority")
    public void iTryToOpenATicketWithoutAPriority() {
        Map<String, Object> body = body("Flat tyre", "Front left tyre is flat", null);
        body.remove("priority");
        open(body);
    }

    @When("I try to assign it to a trip")
    public void iTryToAssignItToATrip() {
        Hub hub = vehicle.getHub();
        Trip created = TestData.trip(common.loggedInCompany(), hub, null);
        created.setTitle("Ria at sunset");
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
                + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setScheduledStart(clock.instant().plusSeconds(24 * 3600L));
        created.setScheduledEnd(clock.instant().plusSeconds(25 * 3600L));
        created.setCapacity(vehicle.getSeatCapacity());
        created.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        trip = trips.save(created);
        common.setResponse(given().contentType(ContentType.JSON)
                .body(Map.of("vehicleId", vehicle.getId().toString()))
                .when().put("/api/v1/company/trips/" + trip.getId() + "/assignment"));
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Then
    // ---------------------------------------------------------------------------------------------------------------

    @Then("the ticket is created in the state OPEN, linked to the vehicle and to my company")
    public void theTicketIsCreatedLinkedToTheVehicleAndMyCompany() {
        theTicketIsCreatedInTheStateOpen();
        MaintenanceTicket saved = createdTicket();
        assertThat(saved.getVehicle().getId()).isEqualTo(vehicle.getId());
        assertThat(saved.getCompany().getId()).isEqualTo(common.loggedInCompany().getId());
        assertThat(common.response().<String>path("vehicleId")).isEqualTo(vehicle.getId().toString());
    }

    @Then("the ticket is created in the state OPEN")
    @Then("the new ticket is created in the state OPEN")
    public void theTicketIsCreatedInTheStateOpen() {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(201);
        assertThat(common.response().<String>path("state")).isEqualTo("OPEN");
        MaintenanceTicket saved = createdTicket();
        assertThat(ticketStatuses.findById(saved.getStatus().getId()).orElseThrow().getStatus())
                .isEqualTo(MaintenanceTicketState.OPEN);
        assertThat(tickets.count()).isEqualTo(ticketsBefore + 1);
    }

    @Then("its SLA deadline is set from the opening time and the priority")
    public void itsSlaDeadlineIsSetFromTheOpeningTimeAndThePriority() {
        // HIGH: 4 hours after the opening (BR29)
        MaintenanceTicket saved = createdTicket();
        assertThat(saved.getOpenedAt()).isEqualTo(openedAt);
        assertThat(saved.getSlaDeadline()).isEqualTo(openedAt.plusSeconds(4 * 3600L));
        assertThat(Instant.parse(common.response().path("slaDeadline"))).isEqualTo(saved.getSlaDeadline());
    }

    @Then("the ticket's SLA deadline is {int}:{int} {deadlineDay}")
    public void theTicketsSlaDeadlineIs(int hour, int minute, int daysLater) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(201);
        LocalDate openingDay = LocalDate.ofInstant(openedAt, ClockConfig.PLATFORM_ZONE);
        Instant expected = ZonedDateTime.of(openingDay.plusDays(daysLater), LocalTime.of(hour, minute),
                ClockConfig.PLATFORM_ZONE).toInstant();
        assertThat(Instant.parse(common.response().path("slaDeadline"))).isEqualTo(expected);
        assertThat(createdTicket().getSlaDeadline()).isEqualTo(expected);
    }

    @ParameterType("the same day|the next day|three days later")
    public int deadlineDay(String text) {
        return switch (text) {
            case "the same day" -> 0;
            case "the next day" -> 1;
            default -> 3;
        };
    }

    @Then("the vehicle's state changes to UNDER_MAINTENANCE")
    public void theVehiclesStateChangesToUnderMaintenance() {
        assertThat(currentState()).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    @Then("the vehicle's state is unchanged")
    public void theVehiclesStateIsUnchanged() {
        assertThat(currentState()).isEqualTo(initialState);
    }

    @Then("the ticket appears in my company's list of open tickets")
    public void theTicketAppearsInMyCompanysListOfOpenTickets() {
        String id = common.response().path("id");
        List<String> states = given().when().get(TICKETS)
                .then().statusCode(200)
                .extract().path("findAll { it.id == '%s' }.state".formatted(id));
        assertThat(states).containsExactly("OPEN");
    }

    @Then("the vehicle can't be assigned to the trip")
    public void theVehicleCantBeAssignedToTheTrip() {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(422);
        assertThat(trips.findById(trip.getId()).orElseThrow().getVehicle()).isNull();
        List<String> offered = given().when().get("/api/v1/company/trips/" + trip.getId() + "/assignable-vehicles")
                .then().statusCode(200).extract().path("id");
        assertThat(offered).doesNotContain(vehicle.getId().toString());
        assertThat(currentState()).isEqualTo(VehicleState.UNDER_MAINTENANCE);
    }

    @Then("the request is refused")
    public void theRequestIsRefused() {
        assertThat(common.response().statusCode()).isEqualTo(422);
        assertThat(common.response().<String>path("detail")).isNotBlank();
    }

    @Then("the request is refused with a validation error")
    public void theRequestIsRefusedWithAValidationError() {
        assertThat(common.response().statusCode()).isEqualTo(400);
        assertThat(common.response().<Map<String, String>>path("errors")).isNotEmpty();
    }

    @Then("no ticket is created")
    public void noTicketIsCreated() {
        assertThat(tickets.count()).isEqualTo(ticketsBefore);
    }

    private void open(Map<String, Object> body) {
        ticketsBefore = tickets.count();
        openedAt = clock.instant();
        Response response = given().contentType(ContentType.JSON).body(body).when().post(TICKETS);
        common.setResponse(response);
    }

    private Map<String, Object> body(String title, String description, String priority) {
        Map<String, Object> body = new HashMap<>();
        body.put("vehicleId", vehicle.getId().toString());
        body.put("title", title);
        body.put("description", description);
        body.put("priority", priority);
        return body;
    }

    private MaintenanceTicket createdTicket() {
        String id = common.response().path("id");
        assertThat(id).as(common.response().asString()).isNotNull();
        return tickets.findById(UUID.fromString(id)).orElseThrow();
    }

    private Vehicle saveVehicle(Company company, VehicleState state) {
        Hub hub = hubs.save(TestData.hub(company, null));
        Vehicle saved = TestData.vehicle(company, hub);
        saved.setCode("MNT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        saved.setType(vehicleTypes.findByType(VehicleCategory.KART).orElseThrow());
        saved.setEnergyLevel(new BigDecimal("80"));
        saved.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        saved = vehicles.save(saved);
        initialState = state;
        vehicleSteps.track(saved);
        return saved;
    }

    private VehicleState currentState() {
        Vehicle reloaded = vehicles.findById(vehicle.getId()).orElseThrow();
        return vehicleStatuses.findById(reloaded.getStatus().getId()).orElseThrow().getStatus();
    }
}
