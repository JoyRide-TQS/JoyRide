package ua.tqs.joyride.integration.api.operator;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.support.TestCurrentUserConfiguration;
import ua.tqs.joyride.support.TestCurrentUserProvider;

/**
 * REST API to register and edit vehicles (SCRUM-52): POST /api/v1/vehicles and PUT /api/v1/vehicles/{id}, scoped
 * to the operator's company. The business rules are unit tested in VehicleRegistrationServiceTest; this checks the
 * contract: status codes, problem details with one message per invalid field, and what the API ignores.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class})
class VehicleRegistrationControllerIT {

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

    private Company companyA;
    private Company companyB;
    private Hub hubA;
    private Hub hubB;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.requestSpecification = new RequestSpecBuilder()
            .addHeader("Authorization", "Bearer " + TestCurrentUserProvider.BEARER_TOKEN).build();
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        hubA = hubs.save(TestData.hub(companyA, null));
        hubB = hubs.save(TestData.hub(companyB, null));
        currentUser.logInAsOperatorOf(companyA.getId());
    }

    @AfterEach
    void tearDown() {
        RestAssured.reset();
        currentUser.logOut();
        vehicles.deleteAllInBatch();
        hubs.deleteAllInBatch();
        companies.deleteAllInBatch();
    }

    // ---------------------------------------------------------------------------------------------------------------
    // POST /api/v1/vehicles
    // ---------------------------------------------------------------------------------------------------------------

    @Test
    void registersAnInactiveVehicleAndPointsToIt() { // AC1
        Response response = register(registration());

        response.then().statusCode(201)
            .header("Location", endsWith(VEHICLES + "/" + response.path("id")))
            .body("id", notNullValue())
            .body("code", equalTo("BUS-01"))
            .body("type", equalTo("TOURIST_TRAIN"))
            .body("energyType", equalTo("DIESEL"))
            .body("licenceCategory", equalTo("D"))
            .body("seatCapacity", equalTo(30))
            .body("hubId", equalTo(hubA.getId().toString()))
            .body("description", equalTo("Red city train"))
            .body("state", equalTo("INACTIVE"));

        Vehicle saved = vehicles.findById(UUID.fromString(response.path("id"))).orElseThrow();
        assertThat(saved.getCompany().getId()).isEqualTo(companyA.getId());

        given().when().get(VEHICLES)
            .then().statusCode(200).body("find { it.code == 'BUS-01' }.state", equalTo("INACTIVE"));
    }

    @Test
    void registersAVehicleWithoutADescription() { // AC2: the description is the only optional field
        Map<String, Object> body = registration();
        body.remove("description");

        register(body).then().statusCode(201);
    }

    @ParameterizedTest
    @ValueSource(strings = {"code", "type", "energyType", "licenceCategory", "seatCapacity", "hubId"})
    void refusesARegistrationWithoutARequiredField(String field) { // AC2
        Map<String, Object> body = registration();
        body.remove(field);

        register(body).then().statusCode(400).contentType(PROBLEM_JSON)
            .body("errors", hasKey(field));
        assertThat(vehicles.count()).isZero();
    }

    @Test
    void refusesABlankCode() { // AC2
        Map<String, Object> body = registration();
        body.put("code", "   ");

        register(body).then().statusCode(400).body("errors", hasKey("code"));
    }

    @ParameterizedTest
    @CsvSource({"licenceCategory, pesados", "energyType, STEAM", "type, SUBMARINE"})
    void refusesAValueOutsideThePlatformsLists(String field, String value) { // AC4, and the fixed lists
        Map<String, Object> body = registration();
        body.put(field, value);

        register(body).then().statusCode(400).contentType(PROBLEM_JSON);
        assertThat(vehicles.count()).isZero();
    }

    @Test
    void acceptsEveryLicenceCategoryOfThePlatform() { // AC4
        int i = 0;
        for (LicenceCategory category : LicenceCategory.values()) {
            Map<String, Object> body = registration();
            body.put("code", "LIC-" + i++);
            body.put("licenceCategory", category.name());

            register(body).then().statusCode(201).body("licenceCategory", equalTo(category.name()));
        }
    }

    @Test
    void refusesZeroSeatsAndAcceptsOne() { // AC5
        Map<String, Object> body = registration();
        body.put("seatCapacity", 0);
        register(body).then().statusCode(400).body("errors", hasKey("seatCapacity"));

        body.put("seatCapacity", 1);
        register(body).then().statusCode(201).body("seatCapacity", equalTo(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"BUS-01", "bus-01"})
    void refusesACodeAlreadyUsedByAnyCompany(String code) { // AC3
        vehicle(companyB, hubB, "BUS-01", VehicleState.AVAILABLE);
        Map<String, Object> body = registration();
        body.put("code", code);

        register(body).then().statusCode(409).contentType(PROBLEM_JSON)
            .body("detail", containsString("already in use"));
        assertThat(vehicles.count()).isEqualTo(1);
    }

    @Test
    void refusesAVehicleWhenTheHubIsFull() { // AC6, BR4
        hubA.setMaxVehicles(1);
        hubs.save(hubA);
        vehicle(companyA, hubA, "BUS-00", VehicleState.AVAILABLE);

        register(registration()).then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("full"));
    }

    @Test
    void refusesAHubOfAnotherCompany() { // AC11, BR3
        Map<String, Object> body = registration();
        body.put("hubId", hubB.getId().toString());

        register(body).then().statusCode(403).contentType(PROBLEM_JSON);
        assertThat(vehicles.count()).isZero();
    }

    @Test
    void refusesAHubThatDoesNotExist() {
        Map<String, Object> body = registration();
        body.put("hubId", UUID.randomUUID().toString());

        register(body).then().statusCode(404).contentType(PROBLEM_JSON);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // PUT /api/v1/vehicles/{id}
    // ---------------------------------------------------------------------------------------------------------------

    @Test
    void editsAVehicleAndTheChangesAppearInTheFleet() { // AC7
        Vehicle vehicle = vehicle(companyA, hubA, "BUS-01", VehicleState.AVAILABLE);
        Hub otherHubA = hubs.save(secondHubOf(companyA));
        Map<String, Object> body = edit(EnergyType.ELECTRIC, LicenceCategory.B, 2, otherHubA, "Two-seat kart");

        update(vehicle, body).then().statusCode(200)
            .body("id", equalTo(vehicle.getId().toString()))
            .body("code", equalTo("BUS-01"))
            .body("type", equalTo("TOURIST_TRAIN"))
            .body("energyType", equalTo("ELECTRIC"))
            .body("licenceCategory", equalTo("B"))
            .body("seatCapacity", equalTo(2))
            .body("hubId", equalTo(otherHubA.getId().toString()))
            .body("description", equalTo("Two-seat kart"))
            .body("state", equalTo("AVAILABLE"));

        given().when().get(VEHICLES + "/" + vehicle.getId())
            .then().statusCode(200).body("energyType", equalTo("ELECTRIC")).body("seatCapacity", equalTo(2));
    }

    @Test
    void ignoresTheCodeStateAndTelemetryInAnEdit() { // AC10; the code identifies the vehicle and is not editable
        Vehicle vehicle = vehicle(companyA, hubA, "BUS-01", VehicleState.INACTIVE);
        Map<String, Object> body = edit(EnergyType.DIESEL, LicenceCategory.D, 30, hubA, "New description");
        body.put("code", "BUS-99");
        body.put("state", "AVAILABLE");
        body.put("energyLevel", 5);
        body.put("latitude", 41.0);
        body.put("longitude", -8.0);
        body.put("lastTelemetryAt", "2026-01-01T00:00:00Z");

        update(vehicle, body).then().statusCode(200)
            .body("code", equalTo("BUS-01"))
            .body("state", equalTo("INACTIVE"))
            .body("energyLevel", equalTo(87.5f))
            .body("description", equalTo("New description"));

        Vehicle stored = vehicles.findById(vehicle.getId()).orElseThrow();
        assertThat(stored.getLatitude()).isEqualByComparingTo("40.641200");
        assertThat(stored.getLongitude()).isEqualByComparingTo("-8.654100");
        assertThat(stored.getLastTelemetryAt()).isEqualTo(TestData.NOW);
    }

    @Test
    void ignoresTheTypeInAnEdit() { // a vehicle's type is set when it is registered and never changes
        Vehicle vehicle = vehicle(companyA, hubA, "BUS-01", VehicleState.AVAILABLE);
        Map<String, Object> body = edit(EnergyType.DIESEL, LicenceCategory.D, 30, hubA, "New description");
        body.put("type", "KART");

        update(vehicle, body).then().statusCode(200)
            .body("type", equalTo("TOURIST_TRAIN"))
            .body("description", equalTo("New description"));
        given().when().get(VEHICLES + "/" + vehicle.getId())
            .then().statusCode(200).body("type", equalTo("TOURIST_TRAIN"));
    }

    @Test
    void refusesAnEditWithoutARequiredField() { // AC2 applies to edits too
        Vehicle vehicle = vehicle(companyA, hubA, "BUS-01", VehicleState.AVAILABLE);
        Map<String, Object> body = edit(EnergyType.ELECTRIC, LicenceCategory.B, 2, hubA, null);
        body.remove("seatCapacity");

        update(vehicle, body).then().statusCode(400).body("errors", hasKey("seatCapacity"));
    }

    @Test
    void refusesToChangeTheHubOfAReservedVehicle() { // AC8
        Vehicle vehicle = vehicle(companyA, hubA, "BUS-01", VehicleState.RESERVED);
        Hub otherHubA = hubs.save(secondHubOf(companyA));

        update(vehicle, edit(EnergyType.DIESEL, LicenceCategory.D, 30, otherHubA, null))
            .then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("reserved or in use"));
    }

    @Test
    void refusesToEditAVehicleOfAnotherCompany() { // AC11, BR3
        Vehicle vehicle = vehicle(companyB, hubB, "BUS-01", VehicleState.AVAILABLE);

        update(vehicle, edit(EnergyType.ELECTRIC, LicenceCategory.B, 2, hubB, "Changed"))
            .then().statusCode(403).contentType(PROBLEM_JSON)
            .body(not(containsString("BUS-01")));
        assertThat(vehicles.findById(vehicle.getId()).orElseThrow().getDescription())
            .isEqualTo("Synthetic vehicle for tests");
    }

    @Test
    void refusesToEditAVehicleThatDoesNotExist() {
        given().contentType(ContentType.JSON)
            .body(edit(EnergyType.ELECTRIC, LicenceCategory.B, 2, hubA, null))
            .when().put(VEHICLES + "/" + UUID.randomUUID())
            .then().statusCode(404).contentType(PROBLEM_JSON);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------------------------

    /** A valid registration at company A's hub. */
    private Map<String, Object> registration() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", "BUS-01");
        body.put("type", "TOURIST_TRAIN");
        body.put("energyType", "DIESEL");
        body.put("licenceCategory", "D");
        body.put("seatCapacity", 30);
        body.put("hubId", hubA.getId().toString());
        body.put("description", "Red city train");
        return body;
    }

    private static Map<String, Object> edit(EnergyType energy, LicenceCategory licence, int seats, Hub hub,
            String description) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("energyType", energy.name());
        body.put("licenceCategory", licence.name());
        body.put("seatCapacity", seats);
        body.put("hubId", hub.getId().toString());
        body.put("description", description);
        return body;
    }

    private static Response register(Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().post(VEHICLES);
    }

    private static Response update(Vehicle vehicle, Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().put(VEHICLES + "/" + vehicle.getId());
    }

    /** A 30-seat diesel tourist train needing a D licence. */
    private Vehicle vehicle(Company company, Hub hub, String code, VehicleState state) {
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.TOURIST_TRAIN).orElseThrow());
        vehicle.setEnergyType(EnergyType.DIESEL);
        vehicle.setLicenceCategory(LicenceCategory.D);
        vehicle.setSeatCapacity(30);
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        return vehicles.save(vehicle);
    }

    /** Another hub of the company; hub names are unique within a company. */
    private static Hub secondHubOf(Company company) {
        Hub hub = TestData.hub(company, null);
        hub.setName("Second Test Hub");
        return hub;
    }
}
