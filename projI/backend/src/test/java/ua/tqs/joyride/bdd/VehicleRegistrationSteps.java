package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static ua.tqs.joyride.bdd.HttpAssertions.assertStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleType;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;

/**
 * Steps of vehicle_registration.feature (SCRUM-52). They drive the REST API, like the web UI will: POST
 * /api/v1/vehicles registers a vehicle, PUT /api/v1/vehicles/{id} edits one. Logging in is in {@link CommonSteps},
 * the hubs in {@link HubSteps}, the {state} parameter in {@link VehicleSteps}.
 */
public class VehicleRegistrationSteps {

    private static final String VEHICLES = "/api/v1/vehicles";

    private final CommonSteps common;
    private final HubSteps hubSteps;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final VehicleStatusRepository vehicleStatuses;
    private final VehicleTypeRepository vehicleTypes;
    private final TripRepository trips;
    private final TripStatusRepository tripStatuses;
    private final DriverRepository drivers;

    /** The vehicles the scenario saved, by code, and what they looked like right after (to check "unchanged"). */
    private final Map<String, UUID> vehicleIdsByCode = new HashMap<>();
    private final Map<String, Snapshot> snapshotsByCode = new HashMap<>();
    private long vehiclesBeforeRegistering;

    @SuppressWarnings("java:S107") // one repository per table the scenarios set up
    public VehicleRegistrationSteps(CommonSteps common, HubSteps hubSteps, HubRepository hubs,
            VehicleRepository vehicles, VehicleStatusRepository vehicleStatuses, VehicleTypeRepository vehicleTypes,
            TripRepository trips, TripStatusRepository tripStatuses, DriverRepository drivers) {
        this.common = common;
        this.hubSteps = hubSteps;
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.vehicleStatuses = vehicleStatuses;
        this.vehicleTypes = vehicleTypes;
        this.trips = trips;
        this.tripStatuses = tripStatuses;
        this.drivers = drivers;
    }

    /** The editable fields the scenarios name; "hub", "energy type"... map to the API's hubId, energyType... */
    @ParameterType("hub|energy type|licence category|description")
    public String field(String name) {
        return name;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Given
    // ---------------------------------------------------------------------------------------------------------------

    @Given("{string} has a vehicle {string} in {state} state")
    public void companyHasAVehicle(String company, String code, VehicleState state) {
        saveVehicle(common.company(company), code, state, vehicle -> { });
    }

    @Given("{string} has a vehicle {string} in {state} state with {int} seats")
    public void companyHasAVehicleWithSeats(String company, String code, VehicleState state, int seats) {
        saveVehicle(common.company(company), code, state, vehicle -> vehicle.setSeatCapacity(seats));
    }

    @Given("{string} has a vehicle {string} in {state} state with the licence category {word}")
    public void companyHasAVehicleWithLicence(String company, String code, VehicleState state, String category) {
        saveVehicle(common.company(company), code, state,
                vehicle -> vehicle.setLicenceCategory(LicenceCategory.valueOf(category)));
    }

    @Given("the vehicle {string} is assigned to a scheduled trip with a capacity of {int}")
    public void theVehicleIsAssignedToAScheduledTrip(String code, int capacity) {
        saveScheduledTrip(code, capacity, null);
    }

    @Given("the vehicle {string} is assigned to a scheduled trip whose driver has a {word} licence")
    public void theVehicleIsAssignedToATripWithADriver(String code, String category) {
        Vehicle vehicle = vehicle(code);
        Driver driver = TestData.driver(vehicle.getCompany());
        driver.setLicenceCategories(EnumSet.of(LicenceCategory.valueOf(category)));
        saveScheduledTrip(code, 1, drivers.save(driver));
    }

    @Given("I registered a vehicle with the code {string} at the hub {string}")
    public void iRegisteredAVehicleAtTheHub(String code, String hub) {
        iRegisterAVehicleAtTheHub(code, hub);
        assertStatus(common.response(), 201);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // When: register
    // ---------------------------------------------------------------------------------------------------------------

    @When("I register a vehicle {string} of type {word}, energy {word}, licence {word}, with {int} seats, "
            + "at the hub {string}, described as {string}")
    public void iRegisterAVehicle(String code, String type, String energy, String licence, int seats, String hub,
            String description) {
        Map<String, Object> body = registration();
        body.put("code", code);
        body.put("type", type);
        body.put("energyType", energy);
        body.put("licenceCategory", licence);
        body.put("seatCapacity", seats);
        body.put("hubId", hubSteps.hubId(hub));
        body.put("description", description);
        register(body);
    }

    @When("I register a vehicle without its {word}")
    public void iRegisterAVehicleWithout(String field) {
        Map<String, Object> body = registration();
        body.remove(field);
        register(body);
    }

    @When("I register a vehicle with the code {string}")
    public void iRegisterAVehicleWithTheCode(String code) {
        Map<String, Object> body = registration();
        body.put("code", code);
        register(body);
    }

    @When("I register a vehicle with the code {string} at the hub {string}")
    public void iRegisterAVehicleAtTheHub(String code, String hub) {
        Map<String, Object> body = registration();
        body.put("code", code);
        body.put("hubId", hubSteps.hubId(hub));
        register(body);
    }

    @When("I register a vehicle with the licence category {string}")
    public void iRegisterAVehicleWithTheLicenceCategory(String category) {
        Map<String, Object> body = registration();
        body.put("licenceCategory", category);
        register(body);
    }

    @When("I register a vehicle with {int} seat(s)")
    public void iRegisterAVehicleWithSeats(int seats) {
        Map<String, Object> body = registration();
        body.put("code", "SEATS-" + seats);
        body.put("seatCapacity", seats);
        register(body);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // When: edit
    // ---------------------------------------------------------------------------------------------------------------

    @When("I change the vehicle {string} to energy {word}, licence {word}, with {int} seats, "
            + "at the hub {string}, described as {string}")
    public void iChangeTheVehicle(String code, String energy, String licence, int seats, String hub,
            String description) {
        Map<String, Object> body = currentValues(code);
        body.put("energyType", energy);
        body.put("licenceCategory", licence);
        body.put("seatCapacity", seats);
        body.put("hubId", hubSteps.hubId(hub));
        body.put("description", description);
        edit(code, body);
    }

    /** Changes one field to a value different from the vehicle's; everything else is sent unchanged. */
    @When("I try to change the {field} of the vehicle {string}")
    public void iTryToChangeTheFieldOfTheVehicle(String field, String code) {
        Map<String, Object> body = currentValues(code);
        switch (field) {
            case "hub" -> body.put("hubId", hubSteps.hubId("Ilhavo Hub"));
            case "energy type" -> body.put("energyType", EnergyType.HYBRID.name());
            case "licence category" -> body.put("licenceCategory", LicenceCategory.BOAT.name());
            default -> body.put("description", "Changed description");
        }
        edit(code, body);
    }

    @When("I try to change the hub of the vehicle {string} to {string}")
    public void iTryToChangeTheHubOfTheVehicleTo(String code, String hub) {
        Map<String, Object> body = currentValues(code);
        body.put("hubId", hubSteps.hubId(hub));
        edit(code, body);
    }

    @When("I change the seat capacity of the vehicle {string} to {int}")
    public void iChangeTheSeatCapacity(String code, int seats) {
        Map<String, Object> body = currentValues(code);
        body.put("seatCapacity", seats);
        edit(code, body);
    }

    @When("I change the licence category of the vehicle {string} to {word}")
    public void iChangeTheLicenceCategory(String code, String category) {
        Map<String, Object> body = currentValues(code);
        body.put("licenceCategory", category);
        edit(code, body);
    }

    /** AC10: the body also carries the state and the telemetry, which the API must ignore. */
    @When("I change the description of the vehicle {string} and also send a state, energy level, position and "
            + "last telemetry time")
    public void iChangeTheDescriptionAndSendTheStateAndTelemetry(String code) {
        Map<String, Object> body = currentValues(code);
        body.put("description", "Changed description");
        body.put("state", VehicleState.AVAILABLE.name());
        body.put("energyLevel", 5);
        body.put("latitude", 41.000000);
        body.put("longitude", -8.000000);
        body.put("lastTelemetryAt", "2026-01-01T00:00:00Z");
        edit(code, body);
    }

    /** The edit request has no type: the API must ignore one sent anyway. */
    @When("I change the description of the vehicle {string} and also send the type {word}")
    public void iChangeTheDescriptionAndSendTheType(String code, String type) {
        Map<String, Object> body = currentValues(code);
        body.put("description", "Changed description");
        body.put("type", type);
        edit(code, body);
    }

    @When("I view the vehicle {string}")
    public void iViewTheVehicle(String code) {
        common.setResponse(given().when().get(VEHICLES + "/" + vehicleIdsByCode.get(code)));
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Then
    // ---------------------------------------------------------------------------------------------------------------

    @Then("the vehicle is created and linked to {string}")
    public void theVehicleIsCreatedAndLinkedTo(String company) {
        Response response = common.response();
        assertThat(response.statusCode()).isEqualTo(201);
        UUID id = UUID.fromString(response.path("id"));
        assertThat(response.header("Location")).endsWith(VEHICLES + "/" + id);
        Vehicle saved = vehicles.findById(id).orElseThrow();
        assertThat(saved.getCompany().getId()).isEqualTo(common.company(company).getId());
    }

    @Then("the vehicle is not created")
    public void theVehicleIsNotCreated() {
        assertThat(common.response().statusCode()).isBetween(400, 499);
        assertThat(vehicles.count()).isEqualTo(vehiclesBeforeRegistering);
    }

    @Then("{string} appears in my company's list of vehicles with the state {state}")
    public void appearsInTheListWithTheState(String code, VehicleState state) {
        Map<String, Object> listed = listed(code);
        assertThat(listed.get("state")).isEqualTo(state.name());
        assertThat(listed.get("type")).isEqualTo(common.response().path("type"));
        assertThat(listed.get("energyType")).isEqualTo(common.response().path("energyType"));
        assertThat(listed.get("licenceCategory")).isEqualTo(common.response().path("licenceCategory"));
        assertThat(listed.get("seatCapacity")).isEqualTo(common.response().path("seatCapacity"));
        assertThat(listed.get("hubId")).isEqualTo(common.response().path("hubId"));
        assertThat(listed.get("description")).isEqualTo(common.response().path("description"));
    }

    @Then("I am told the code is already in use")
    public void iAmToldTheCodeIsAlreadyInUse() {
        assertThat(common.response().statusCode()).isEqualTo(409);
        assertThat(common.response().<String>path("detail")).contains("already in use");
    }

    @Then("its licence category is {word}")
    public void itsLicenceCategoryIs(String category) {
        assertThat(common.response().<String>path("licenceCategory")).isEqualTo(category);
    }

    @Then("I am told the hub is full")
    public void iAmToldTheHubIsFull() {
        assertThat(common.response().statusCode()).isEqualTo(422);
        assertThat(common.response().<String>path("detail")).contains("full");
    }

    @Then("the changes are saved")
    public void theChangesAreSaved() {
        assertThat(common.response().statusCode()).isEqualTo(200);
    }

    @Then("{string} appears in my company's list of vehicles as a {word}, energy {word}, licence {word}, "
            + "with {int} seats, at the hub {string}, described as {string}")
    public void appearsInTheListWith(String code, String type, String energy, String licence, int seats,
            String hub, String description) {
        Map<String, Object> listed = listed(code);
        assertThat(listed.get("type")).isEqualTo(type);
        assertThat(listed.get("energyType")).isEqualTo(energy);
        assertThat(listed.get("licenceCategory")).isEqualTo(licence);
        assertThat(listed.get("seatCapacity")).isEqualTo(seats);
        assertThat(listed.get("hubId")).isEqualTo(hubSteps.hubId(hub).toString());
        assertThat(listed.get("description")).isEqualTo(description);
    }

    @Then("the change is refused and I am told the vehicle is reserved or in use")
    public void theChangeIsRefusedBecauseReservedOrInUse() {
        assertThat(common.response().statusCode()).isEqualTo(422);
        assertThat(common.response().<String>path("detail")).contains("reserved or in use");
    }

    @Then("the change is refused and I am told the assigned driver doesn't have that licence category")
    public void theChangeIsRefusedBecauseOfTheDriver() {
        assertThat(common.response().statusCode()).isEqualTo(422);
        assertThat(common.response().<String>path("detail")).contains("driver");
    }

    @Then("the vehicle {string} is unchanged")
    public void theVehicleIsUnchanged(String code) {
        assertThat(snapshot(vehicleIdsByCode.get(code))).isEqualTo(snapshotsByCode.get(code));
    }

    @Then("the vehicle {string} keeps its state, energy level, position and last telemetry time")
    public void theVehicleKeepsItsStateAndTelemetry(String code) {
        Snapshot before = snapshotsByCode.get(code);
        Snapshot now = snapshot(vehicleIdsByCode.get(code));
        assertThat(now.statusId()).isEqualTo(before.statusId());
        assertThat(now.energyLevel()).isEqualByComparingTo(before.energyLevel());
        assertThat(now.latitude()).isEqualByComparingTo(before.latitude());
        assertThat(now.longitude()).isEqualByComparingTo(before.longitude());
        assertThat(now.lastTelemetryAt()).isEqualTo(before.lastTelemetryAt());
        assertThat(now.description()).isEqualTo("Changed description");
    }

    @Then("the vehicle {string} is still a {word}")
    public void theVehicleIsStillA(String code, String type) {
        assertThat(common.response().<String>path("type")).isEqualTo(type);
        assertThat(listed(code).get("type")).isEqualTo(type);
        UUID typeId = snapshot(vehicleIdsByCode.get(code)).typeId();
        assertThat(vehicleTypes.findById(typeId).orElseThrow().getType()).isEqualTo(VehicleCategory.valueOf(type));
    }

    @Then("no data of the vehicle {string} is returned")
    public void noDataOfTheVehicleIsReturned(String code) {
        String body = common.response().asString();
        assertThat(body).doesNotContain(code).doesNotContain(snapshotsByCode.get(code).description());
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------------------------

    /** A valid registration at "Aveiro Hub" (from the Background); each step changes what its scenario is about. */
    private Map<String, Object> registration() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", "BUS-01");
        body.put("type", VehicleCategory.TOURIST_TRAIN.name());
        body.put("energyType", EnergyType.DIESEL.name());
        body.put("licenceCategory", LicenceCategory.D.name());
        body.put("seatCapacity", 30);
        body.put("hubId", hubSteps.hubId("Aveiro Hub"));
        body.put("description", "Synthetic city train");
        return body;
    }

    /** The edit body with the vehicle's current values, read from the database (works for any company's vehicle). */
    private Map<String, Object> currentValues(String code) {
        Snapshot current = snapshot(vehicleIdsByCode.get(code));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("energyType", current.energyType().name());
        body.put("licenceCategory", current.licenceCategory().name());
        body.put("seatCapacity", current.seatCapacity());
        body.put("hubId", current.hubId());
        body.put("description", current.description());
        return body;
    }

    private void register(Map<String, Object> body) {
        vehiclesBeforeRegistering = vehicles.count();
        common.setResponse(given().contentType(ContentType.JSON).body(body).when().post(VEHICLES));
    }

    private void edit(String code, Map<String, Object> body) {
        common.setResponse(given().contentType(ContentType.JSON).body(body)
                .when().put(VEHICLES + "/" + vehicleIdsByCode.get(code)));
    }

    /** The vehicle with this code in the logged-in operator's list (GET /api/v1/vehicles). */
    private Map<String, Object> listed(String code) {
        List<Map<String, Object>> fleet = given().when().get(VEHICLES)
                .then().statusCode(200)
                .extract().jsonPath().getList("findAll { it.code == '%s' }".formatted(code));
        assertThat(fleet).hasSize(1);
        return fleet.get(0);
    }

    /** Saves a vehicle at the company's first hub of the scenario (or none), with a type, as the steps expect. */
    private void saveVehicle(Company company, String code, VehicleState state,
            Consumer<Vehicle> customise) {
        Hub hub = hubs.findByCompanyIdOrderByNameAsc(company.getId()).stream().findFirst().orElse(null);
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.TOURIST_TRAIN).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        customise.accept(vehicle);
        Vehicle saved = vehicles.save(vehicle);
        vehicleIdsByCode.put(code, saved.getId());
        snapshotsByCode.put(code, snapshot(saved.getId()));
    }

    private void saveScheduledTrip(String code, int capacity, Driver driver) {
        Vehicle vehicle = vehicle(code);
        Trip trip = TestData.trip(vehicle.getCompany(), vehicle.getHub(), vehicle);
        trip.setCapacity(capacity);
        trip.setDriver(driver);
        trip.setStatus(tripStatuses.findByStatus(TripState.SCHEDULED).orElseThrow());
        trips.save(trip);
    }

    private Vehicle vehicle(String code) {
        return vehicles.findById(vehicleIdsByCode.get(code)).orElseThrow();
    }

    /** The vehicle's stored values; the links are kept as ids, which Hibernate reads without loading them. */
    private Snapshot snapshot(UUID id) {
        Vehicle vehicle = vehicles.findById(id).orElseThrow();
        return new Snapshot(
                vehicle.getDescription(), vehicle.getSeatCapacity(), vehicle.getEnergyType(),
                vehicle.getLicenceCategory(), idOf(vehicle.getHub()), idOf(vehicle.getType()),
                vehicle.getStatus().getId(), vehicle.getEnergyLevel(), vehicle.getLatitude(), vehicle.getLongitude(),
                vehicle.getLastTelemetryAt());
    }

    private static UUID idOf(Hub hub) {
        return hub == null ? null : hub.getId();
    }

    private static UUID idOf(VehicleType type) {
        return type == null ? null : type.getId();
    }

    private record Snapshot(String description, Integer seatCapacity, EnergyType energyType,
            LicenceCategory licenceCategory, UUID hubId, UUID typeId, UUID statusId, BigDecimal energyLevel,
            BigDecimal latitude, BigDecimal longitude, Instant lastTelemetryAt) {
    }
}
