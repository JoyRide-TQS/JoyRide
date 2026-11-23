package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.config.HeaderConfig;
import io.restassured.http.ContentType;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;

/**
 * Steps of trip_creation.feature (SCRUM-54). They drive the operator's trips API ({@code /api/v1/company/trips})
 * like the web UI does, and the tourists' search for AC9; logging in, the companies and the hubs are in
 * {@link CommonSteps} and {@link HubSteps}. A trip not described by the step is a valid one: "Ria at sunset" from
 * "Aveiro Hub", along the Ria from "Canal Central" to "Costa Nova", on 2026-12-02 from 16:00 to 17:30 UTC, 20 seats at
 * 15.00 per seat.
 */
public class TripCreationSteps {

    private static final String COMPANY_TRIPS = "/api/v1/company/trips";
    private static final String TOURIST_SEARCH = "/api/v1/trips";

    private final CommonSteps common;
    private final HubSteps hubSteps;
    private final TripRepository trips;
    private final VehicleRepository vehicles;
    private final VehicleTypeRepository vehicleTypes;
    private final DriverRepository drivers;

    private final Map<String, UUID> tripIdsByTitle = new HashMap<>();
    private long tripsBeforeCreating;

    public TripCreationSteps(CommonSteps common, HubSteps hubSteps, TripRepository trips, VehicleRepository vehicles,
            VehicleTypeRepository vehicleTypes, DriverRepository drivers) {
        this.common = common;
        this.hubSteps = hubSteps;
        this.trips = trips;
        this.vehicles = vehicles;
        this.vehicleTypes = vehicleTypes;
        this.drivers = drivers;
    }

    /** What the trip has been given for AC9. */
    public enum Assignment {
        NOTHING, VEHICLE_ONLY, DRIVER_ONLY, BOTH
    }

    @ParameterType("no vehicle and no driver|a vehicle but no driver|a driver but no vehicle|a vehicle and a driver")
    public Assignment assignment(String text) {
        return switch (text) {
            case "a vehicle but no driver" -> Assignment.VEHICLE_ONLY;
            case "a driver but no vehicle" -> Assignment.DRIVER_ONLY;
            case "a vehicle and a driver" -> Assignment.BOTH;
            default -> Assignment.NOTHING;
        };
    }

    @ParameterType("shown|not shown")
    public boolean shown(String text) {
        return "shown".equals(text);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Given
    // ---------------------------------------------------------------------------------------------------------------

    @Given("I created the trip {string} in the state SCHEDULED")
    public void iCreatedTheTrip(String title) {
        Map<String, Object> body = trip();
        body.put("title", title);
        create(body);
        assertThat(common.response().statusCode()).isEqualTo(201);
        assertThat(common.response().<String>path("state")).isEqualTo("SCHEDULED");
    }

    /** Vehicles and drivers are assigned directly in the database: assigning them is another story. */
    @Given("the trip {string} has {assignment}")
    public void theTripHas(String title, Assignment assignment) {
        Trip trip = trips.findById(tripIdsByTitle.get(title)).orElseThrow();
        Company company = common.loggedInCompany();
        if (assignment == Assignment.VEHICLE_ONLY || assignment == Assignment.BOTH) {
            Vehicle vehicle = TestData.vehicle(company, trip.getHub());
            vehicle.setCode("VH-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            vehicle.setType(vehicleTypes.findByType(VehicleCategory.MOLICEIRO).orElseThrow());
            trip.setVehicle(vehicles.save(vehicle));
        }
        if (assignment == Assignment.DRIVER_ONLY || assignment == Assignment.BOTH) {
            trip.setDriver(drivers.save(TestData.driverWithUniqueLicence(company)));
        }
        trips.save(trip);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // When
    // ---------------------------------------------------------------------------------------------------------------

    @When("I create a trip {string} from the hub {string} along {string} to {string}, from {string} to {string}, "
            + "with {int} seats at {bigdecimal} per seat")
    public void iCreateATrip(String title, String hub, String departure, String arrival, String start, String end,
            int capacity, BigDecimal price) {
        Map<String, Object> body = trip();
        body.put("title", title);
        body.put("hubId", hubSteps.hubId(hub).toString());
        body.put("route", List.of(stop(departure, 40.6411, -8.6536), stop(arrival, 40.6119, -8.7517)));
        body.put("scheduledStart", start);
        body.put("scheduledEnd", end);
        body.put("capacity", capacity);
        body.put("pricePerSeat", price);
        create(body);
    }

    @When("I create a trip from {string} to {string}")
    public void iCreateATripFromTo(String start, String end) {
        Map<String, Object> body = trip();
        body.put("scheduledStart", start);
        body.put("scheduledEnd", end);
        create(body);
    }

    @When("I create a trip from the hub {string}")
    public void iCreateATripFromTheHub(String hub) {
        Map<String, Object> body = trip();
        body.put("hubId", hubSteps.hubId(hub).toString());
        create(body);
    }

    @When("I create a trip with {word} {bigdecimal}")
    public void iCreateATripWith(String field, BigDecimal value) {
        Map<String, Object> body = trip();
        body.put(field, value);
        create(body);
    }

    @When("I create a trip whose route has {int} stops")
    public void iCreateATripWhoseRouteHas(int stops) {
        Map<String, Object> body = trip();
        List<Map<String, Object>> route = new ArrayList<>();
        for (int i = 0; i < stops; i++) {
            route.add(stop("Canal Central", 40.6411, -8.6536));
        }
        body.put("route", route);
        create(body);
    }

    @When("I create a trip without the {word}")
    public void iCreateATripWithout(String field) {
        Map<String, Object> body = trip();
        body.remove(field);
        create(body);
    }

    /**
     * Another person, logged in as a tourist, searches without filters. Their token replaces the operator's for this
     * request only (adding it would send both).
     */
    @When("a tourist searches for available trips")
    public void aTouristSearchesForAvailableTrips() {
        common.setResponse(given()
                .config(RestAssured.config().headerConfig(
                        HeaderConfig.headerConfig().overwriteHeadersWithName(HttpHeaders.AUTHORIZATION)))
                .header(HttpHeaders.AUTHORIZATION, common.anotherTouristAuthorization())
                .when().get(TOURIST_SEARCH));
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Then
    // ---------------------------------------------------------------------------------------------------------------

    @Then("the trip is created and linked to {string}")
    public void theTripIsCreatedAndLinkedTo(String companyName) {
        assertThat(common.response().statusCode()).isEqualTo(201);
        Trip saved = trips.findById(UUID.fromString(common.response().path("id"))).orElseThrow();
        assertThat(saved.getCompany().getId()).isEqualTo(common.company(companyName).getId());
    }

    @Then("{string} appears in my company's list of trips with the state {word}")
    public void appearsInMyCompanysListOfTrips(String title, String state) {
        List<Map<String, Object>> listed = given().when().get(COMPANY_TRIPS)
                .then().statusCode(200).extract().jsonPath().getList("$");
        assertThat(listed).filteredOn(trip -> title.equals(trip.get("title")))
                .singleElement().extracting(trip -> trip.get("state")).isEqualTo(state);
    }

    @Then("the trip's duration is {int} minutes")
    public void theTripsDurationIs(int minutes) {
        assertThat(common.response().statusCode()).isEqualTo(201);
        assertThat(common.response().<Integer>path("durationMinutes")).isEqualTo(minutes);
    }

    @Then("the trip details show a duration of {int} minutes")
    public void theTripDetailsShowADurationOf(int minutes) {
        String id = common.response().path("id");
        Integer shown = given().when().get(COMPANY_TRIPS + "/" + id)
                .then().statusCode(200).extract().path("durationMinutes");
        assertThat(shown).isEqualTo(minutes);
    }

    @Then("the trip is not created")
    public void theTripIsNotCreated() {
        assertThat(common.response().statusCode()).isBetween(400, 499);
        assertThat(trips.count()).isEqualTo(tripsBeforeCreating);
    }

    @Then("I see an error message explaining the schedule is invalid")
    public void iSeeAnErrorMessageExplainingTheScheduleIsInvalid() {
        assertThat(common.response().statusCode()).isEqualTo(422);
        assertThat(common.response().<String>path("detail")).contains("scheduled");
    }

    @Then("I see an error message indicating the field {string} is invalid")
    public void iSeeAnErrorMessageIndicatingTheFieldIsInvalid(String field) {
        assertThat(common.response().statusCode()).isEqualTo(400);
        assertThat(common.response().<String>path("errors." + field)).isNotBlank();
    }

    @Then("I see an error message indicating the route is incomplete")
    public void iSeeAnErrorMessageIndicatingTheRouteIsIncomplete() {
        assertThat(common.response().statusCode()).isEqualTo(400);
        assertThat(common.response().<String>path("errors.route")).contains("departure point and an arrival point");
    }

    @Then("I see that the field {string} is missing")
    public void iSeeThatTheFieldIsMissing(String field) {
        assertThat(common.response().statusCode()).isEqualTo(400);
        assertThat(common.response().<String>path("errors." + field)).isNotBlank();
    }

    @Then("the trip {string} is {shown} in the results")
    public void theTripIsShownInTheResults(String title, boolean shown) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
        List<String> titles = common.response().jsonPath().getList("title");
        if (shown) {
            assertThat(titles).contains(title);
        } else {
            assertThat(titles).doesNotContain(title);
        }
    }

    // ---------------------------------------------------------------------------------------------------------------

    private void create(Map<String, Object> body) {
        tripsBeforeCreating = trips.count();
        common.setResponse(given().contentType(ContentType.JSON).body(body).when().post(COMPANY_TRIPS));
        if (common.response().statusCode() == 201) {
            tripIdsByTitle.put(common.response().path("title"), UUID.fromString(common.response().path("id")));
        }
    }

    private Map<String, Object> trip() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "Ria at sunset");
        body.put("hubId", hubSteps.hubId("Aveiro Hub").toString());
        body.put("route", List.of(stop("Canal Central", 40.6411, -8.6536), stop("Costa Nova", 40.6119, -8.7517)));
        body.put("scheduledStart", "2026-12-02T16:00:00Z");
        body.put("scheduledEnd", "2026-12-02T17:30:00Z");
        body.put("capacity", 20);
        body.put("pricePerSeat", new BigDecimal("15.00"));
        return body;
    }

    private static Map<String, Object> stop(String name, double latitude, double longitude) {
        Map<String, Object> stop = new LinkedHashMap<>();
        stop.put("name", name);
        stop.put("latitude", latitude);
        stop.put("longitude", longitude);
        return stop;
    }
}
