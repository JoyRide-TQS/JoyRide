package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpHeaders;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.config.HeaderConfig;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;

/**
 * Steps of trip_assignment.feature (SCRUM-56). The operator assigns through the API
 * ({@code PUT /api/v1/company/trips/{id}/assignment}) and opens the options
 * ({@code GET .../assignable-vehicles} and {@code .../assignable-drivers}); the vehicles and drivers the scenarios
 * start from are saved directly, as their own stories (SCRUM-52, SCRUM-53) own them. The trips come from the steps of
 * {@link TripChangeSteps}; they are found here by title, which is unique in each scenario.
 */
public class TripAssignmentSteps {

    private static final String COMPANY_TRIPS = "/api/v1/company/trips";

    private final CommonSteps common;
    private final HubSteps hubSteps;
    private final TripRepository trips;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final VehicleStatusRepository vehicleStatuses;
    private final VehicleTypeRepository vehicleTypes;
    private final DriverRepository drivers;

    private final Map<String, UUID> vehicleIdsByCode = new HashMap<>();
    private final Map<String, UUID> driverIdsByName = new HashMap<>();
    private Response offeredVehicles;
    private Response offeredDrivers;

    @SuppressWarnings("java:S107") // one repository per table the scenarios fill or read
    public TripAssignmentSteps(CommonSteps common, HubSteps hubSteps, TripRepository trips, HubRepository hubs,
            VehicleRepository vehicles, VehicleStatusRepository vehicleStatuses, VehicleTypeRepository vehicleTypes,
            DriverRepository drivers) {
        this.common = common;
        this.hubSteps = hubSteps;
        this.trips = trips;
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.vehicleStatuses = vehicleStatuses;
        this.vehicleTypes = vehicleTypes;
        this.drivers = drivers;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Given
    // ---------------------------------------------------------------------------------------------------------------

    @Given("{string} has the vehicle {string} at {string}: {state}, {int}% energy, {int} seats, licence {word}")
    public void companyHasTheVehicle(String companyName, String code, String hubName, VehicleState state,
            int energy, int seats, String licence) {
        Hub hub = hubs.findById(hubSteps.hubId(hubName)).orElseThrow();
        Vehicle vehicle = TestData.vehicle(common.company(companyName), hub);
        vehicle.setCode(code);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        vehicle.setEnergyLevel(BigDecimal.valueOf(energy));
        vehicle.setSeatCapacity(seats);
        vehicle.setLicenceCategory(LicenceCategory.valueOf(licence));
        vehicleIdsByCode.put(code, vehicles.save(vehicle).getId());
    }

    @Given("{string} has the driver {string} with the licences {string}, valid until {string}")
    public void companyHasTheDriver(String companyName, String fullName, String licences, String expiry) {
        Driver driver = TestData.driverWithUniqueLicence(common.company(companyName));
        String[] names = fullName.split(" ", 2);
        driver.setFname(names[0]);
        driver.setLname(names[1]);
        driver.setLicenceCategories(licenceCategories(licences));
        driver.setLicenceExpiry(LocalDate.parse(expiry));
        driverIdsByName.put(fullName, drivers.save(driver).getId());
    }

    @Given("I have assigned the vehicle {string} and the driver {string} to the trip {string}")
    public void iHaveAssigned(String code, String driverName, String title) {
        iAssign(code, driverName, title);
        theAssignmentIsAccepted();
    }

    @Given("I have assigned only the driver {string} to the trip {string}")
    public void iHaveAssignedOnlyTheDriver(String driverName, String title) {
        iAssignOnlyThe("driver", driverName, title);
        theAssignmentIsAccepted();
    }

    // ---------------------------------------------------------------------------------------------------------------
    // When
    // ---------------------------------------------------------------------------------------------------------------

    @When("I assign the vehicle {string} and the driver {string} to the trip {string}")
    public void iAssign(String code, String driverName, String title) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("vehicleId", vehicleId(code).toString());
        body.put("driverId", driverId(driverName).toString());
        assign(title, body);
    }

    @When("I assign only the {word} {string} to the trip {string}")
    public void iAssignOnlyThe(String resource, String name, String title) {
        Map<String, Object> body = new LinkedHashMap<>();
        if ("vehicle".equals(resource)) {
            body.put("vehicleId", vehicleId(name).toString());
        } else {
            body.put("driverId", driverId(name).toString());
        }
        assign(title, body);
    }

    @When("I open the options to assign to the trip {string}")
    public void iOpenTheOptions(String title) {
        UUID tripId = trip(title).getId();
        offeredVehicles = given().when().get(COMPANY_TRIPS + "/" + tripId + "/assignable-vehicles");
        offeredDrivers = given().when().get(COMPANY_TRIPS + "/" + tripId + "/assignable-drivers");
    }

    @When("I send the vehicle {string} to maintenance")
    public void iSendTheVehicleToMaintenance(String code) {
        // SCRUM-66: only opening a maintenance ticket puts a vehicle into maintenance
        common.setResponse(given().contentType(ContentType.JSON)
                .body(Map.of("vehicleId", vehicleId(code).toString(), "title", "Broken engine", "priority", "HIGH"))
                .when().post("/api/v1/maintenance-tickets"));
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(201);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Then
    // ---------------------------------------------------------------------------------------------------------------

    @Then("the trip {string} is linked to the vehicle {string} and the driver {string}")
    public void theTripIsLinkedToBoth(String title, String code, String driverName) {
        theAssignmentIsAccepted();
        Trip trip = trip(title);
        assertThat(trip.getVehicle()).as("vehicle").isNotNull();
        assertThat(trip.getVehicle().getId()).isEqualTo(vehicleId(code));
        assertThat(trip.getDriver()).as("driver").isNotNull();
        assertThat(trip.getDriver().getId()).isEqualTo(driverId(driverName));
    }

    @Then("the trip {string} is linked to the {word} {string}")
    public void theTripIsLinkedTo(String title, String resource, String name) {
        theAssignmentIsAccepted();
        Trip trip = trip(title);
        if ("vehicle".equals(resource)) {
            assertThat(trip.getVehicle().getId()).isEqualTo(vehicleId(name));
            assertThat(trip.getDriver()).isNull();
        } else {
            assertThat(trip.getDriver().getId()).isEqualTo(driverId(name));
            assertThat(trip.getVehicle()).isNull();
        }
    }

    @Then("the trip {string} is linked to the driver {string} only")
    public void theTripIsLinkedToTheDriverOnly(String title, String driverName) {
        Trip trip = trip(title);
        assertThat(trip.getVehicle()).as("vehicle").isNull();
        assertThat(trip.getDriver().getId()).isEqualTo(driverId(driverName));
    }

    @Then("the trip {string} is still without a vehicle and a driver")
    public void theTripHasNoVehicleAndNoDriver(String title) {
        Trip trip = trip(title);
        assertThat(trip.getVehicle()).isNull();
        assertThat(trip.getDriver()).isNull();
    }

    @Then("the vehicle {string} is now {state}")
    public void theVehicleIsNow(String code, VehicleState state) {
        assertThat(stateOf(code)).isEqualTo(state);
    }

    @Then("the vehicle {string} stays {state}")
    public void theVehicleStays(String code, VehicleState state) {
        assertThat(stateOf(code)).isEqualTo(state);
    }

    @Then("my company's list of trips shows {string} with the vehicle {string} and the driver {string}")
    public void myListOfTripsShows(String title, String code, String driverName) {
        Response listed = given().when().get(COMPANY_TRIPS);
        assertThat(listed.statusCode()).as(listed.asString()).isEqualTo(200);
        List<Map<String, Object>> found = listed.jsonPath().getList("findAll { it.title == '" + title + "' }");
        assertThat(found).singleElement().satisfies(trip -> {
            assertThat(trip).containsEntry("vehicleId", vehicleId(code).toString());
            assertThat(trip).containsEntry("vehicleCode", code);
            assertThat(trip).containsEntry("driverId", driverId(driverName).toString());
            assertThat(trip).containsEntry("driverName", driverName);
            assertThat(trip).containsEntry("visibleToTourists", true);
        });
    }

    @Then("tourists can find the trip {string}")
    public void touristsCanFindTheTrip(String title) {
        assertThat(asAnotherTourist().when().get("/api/v1/trips/" + trip(title).getId()).statusCode())
                .isEqualTo(200);
    }

    @Then("tourists cannot find the trip {string}")
    public void touristsCannotFindTheTrip(String title) {
        assertThat(asAnotherTourist().when().get("/api/v1/trips/" + trip(title).getId()).statusCode())
                .isEqualTo(404);
    }

    @Then("the assignment is accepted")
    public void theAssignmentIsAccepted() {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
    }

    @Then("the assignment is rejected with a message saying {string}")
    public void theAssignmentIsRejected(String message) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(422);
        assertThat(common.response().<String>path("detail")).containsIgnoringCase(message);
    }

    @Then("the assignment is denied")
    public void theAssignmentIsDenied() {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(403);
    }

    @Then("the vehicles offered are {string}")
    public void theVehiclesOfferedAre(String codes) {
        assertThat(offeredVehicles.statusCode()).as(offeredVehicles.asString()).isEqualTo(200);
        assertThat(offeredVehicles.jsonPath().<String>getList("code")).containsExactlyElementsOf(names(codes));
    }

    @Then("the drivers offered are {string}")
    public void theDriversOfferedAre(String driverNames) {
        assertThat(offeredDrivers.statusCode()).as(offeredDrivers.asString()).isEqualTo(200);
        List<String> offered = offeredDrivers.jsonPath().<Map<String, Object>>getList("$").stream()
                .map(driver -> driver.get("firstName") + " " + driver.get("lastName"))
                .toList();
        assertThat(offered).containsExactlyElementsOf(names(driverNames));
    }

    // ---------------------------------------------------------------------------------------------------------------

    private void assign(String title, Map<String, Object> body) {
        common.setResponse(given().contentType(ContentType.JSON).body(body)
                .when().put(COMPANY_TRIPS + "/" + trip(title).getId() + "/assignment"));
    }

    private Trip trip(String title) {
        List<Trip> found = trips.findAll().stream().filter(trip -> title.equals(trip.getTitle())).toList();
        assertThat(found).as("trips titled " + title).hasSize(1);
        return found.getFirst();
    }

    private VehicleState stateOf(String code) {
        Vehicle vehicle = vehicles.findById(vehicleId(code)).orElseThrow();
        return vehicleStatuses.findById(vehicle.getStatus().getId()).orElseThrow().getStatus();
    }

    private UUID vehicleId(String code) {
        UUID id = vehicleIdsByCode.get(code);
        if (id == null) {
            throw new IllegalArgumentException("No vehicle " + code + " in this scenario");
        }
        return id;
    }

    private UUID driverId(String name) {
        UUID id = driverIdsByName.get(name);
        if (id == null) {
            throw new IllegalArgumentException("No driver " + name + " in this scenario");
        }
        return id;
    }

    /** "A, B, D" as licence categories. */
    private static Set<LicenceCategory> licenceCategories(String licences) {
        return Arrays.stream(licences.split(","))
                .map(String::strip)
                .map(LicenceCategory::valueOf)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(LicenceCategory.class)));
    }

    /** "BUS-01, BUS-02" as a list, in that order. */
    private static List<String> names(String list) {
        return Arrays.stream(list.split(",")).map(String::strip).toList();
    }

    /** A request as a tourist: their token replaces the logged-in operator's for this request only. */
    private RequestSpecification asAnotherTourist() {
        return given()
                .config(RestAssured.config().headerConfig(
                        HeaderConfig.headerConfig().overwriteHeadersWithName(HttpHeaders.AUTHORIZATION)))
                .header(HttpHeaders.AUTHORIZATION, common.anotherTouristAuthorization());
    }
}
