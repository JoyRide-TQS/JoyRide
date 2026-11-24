package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.TripStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;

/**
 * Steps of trip_times_correction.feature (SCRUM-57). The operator starts and ends trips through
 * {@code PUT /api/v1/company/trips/{id}/state} and corrects their times through {@code .../actual-times}; trips that
 * already started or ended are saved directly. The companies, hubs, trips, vehicles and drivers come from the steps of
 * {@link TripChangeSteps}.
 */
public class TripTimesSteps {

    private static final String COMPANY_TRIPS = "/api/v1/company/trips";

    private final CommonSteps common;
    private final TripChangeSteps tripSteps;
    private final TripRepository trips;
    private final TripStatusRepository tripStatuses;
    private final VehicleRepository vehicles;
    private final VehicleStatusRepository vehicleStatuses;

    private Trip snapshot;

    public TripTimesSteps(CommonSteps common, TripChangeSteps tripSteps, TripRepository trips,
            TripStatusRepository tripStatuses, VehicleRepository vehicles, VehicleStatusRepository vehicleStatuses) {
        this.common = common;
        this.tripSteps = tripSteps;
        this.trips = trips;
        this.tripStatuses = tripStatuses;
        this.vehicles = vehicles;
        this.vehicleStatuses = vehicleStatuses;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Given
    // ---------------------------------------------------------------------------------------------------------------

    @Given("the vehicle of the trip {string} is {state}")
    public void theVehicleOfTheTripIs(String title, VehicleState state) {
        setState(tripSteps.trip(title).getVehicle(), state);
    }

    /** The trip already started: IN_PROGRESS since that time, its vehicle IN_USE. */
    @Given("the trip {string} started at {string}")
    public void theTripStartedAt(String title, String startedAt) {
        Trip trip = tripSteps.trip(title);
        trip.setStatus(tripStatuses.findByStatus(TripState.IN_PROGRESS).orElseThrow());
        trip.setActualStart(Instant.parse(startedAt));
        trips.save(trip);
        setState(trip.getVehicle(), VehicleState.IN_USE);
    }

    /** The trip already ended: COMPLETED, with these actual times, its vehicle AVAILABLE again. */
    @Given("the trip {string} ran from {string} to {string}")
    public void theTripRanFrom(String title, String startedAt, String endedAt) {
        Trip trip = tripSteps.trip(title);
        trip.setStatus(tripStatuses.findByStatus(TripState.COMPLETED).orElseThrow());
        trip.setActualStart(Instant.parse(startedAt));
        trip.setActualEnd(Instant.parse(endedAt));
        trips.save(trip);
        setState(trip.getVehicle(), VehicleState.AVAILABLE);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // When
    // ---------------------------------------------------------------------------------------------------------------

    @When("I start the trip {string} at {string}")
    public void iStartTheTripAt(String title, String at) {
        changeState(title, TripState.IN_PROGRESS, at);
    }

    @When("I end the trip {string} at {string}")
    public void iEndTheTripAt(String title, String at) {
        changeState(title, TripState.COMPLETED, at);
    }

    @When("I correct the actual {word} of the trip {string} to {string}")
    public void iCorrectTheActualTime(String which, String title, String time) {
        if ("start".equals(which)) {
            correct(title, time, "");
        } else if ("end".equals(which)) {
            correct(title, "", time);
        } else {
            throw new IllegalArgumentException("Only the actual start or end can be corrected, not " + which);
        }
    }

    /** An empty time is left out of the request, so it stays as it was. */
    @When("I correct the trip {string} to have run from {string} to {string}")
    public void iCorrectTheTripToHaveRun(String title, String start, String end) {
        correct(title, start, end);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Then
    // ---------------------------------------------------------------------------------------------------------------

    @Then("the actual start of the trip {string} is {string}")
    public void theActualStartIs(String title, String expected) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
        assertThat(tripSteps.trip(title).getActualStart()).isEqualTo(Instant.parse(expected));
    }

    @Then("the actual end of the trip {string} is {string}")
    public void theActualEndIs(String title, String expected) {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(200);
        assertThat(tripSteps.trip(title).getActualEnd()).isEqualTo(Instant.parse(expected));
    }

    @Then("the vehicle of the trip {string} is now {state}")
    public void theVehicleOfTheTripIsNow(String title, VehicleState expected) {
        Vehicle vehicle = vehicles.findById(tripSteps.trip(title).getVehicle().getId()).orElseThrow();
        assertThat(vehicleStatuses.findById(vehicle.getStatus().getId()).orElseThrow().getStatus())
                .isEqualTo(expected);
    }

    /** The driver is among those the operator is offered for another trip that overlaps the ended one's schedule. */
    @Then("the driver of the trip {string} can be assigned to the trip {string}")
    public void theDriverCanBeAssignedTo(String title, String otherTitle) {
        String driverId = tripSteps.trip(title).getDriver().getId().toString();
        Response offered = given().when()
                .get(COMPANY_TRIPS + "/" + tripSteps.trip(otherTitle).getId() + "/assignable-drivers");
        assertThat(offered.statusCode()).as(offered.asString()).isEqualTo(200);
        assertThat(offered.jsonPath().getList("id", String.class)).contains(driverId);
    }

    @Then("the correction is rejected")
    public void theCorrectionIsRejected() {
        assertThat(common.response().statusCode()).as(common.response().asString()).isEqualTo(422);
    }

    @Then("the correction is rejected with a message saying {string}")
    public void theCorrectionIsRejectedWithAMessageSaying(String message) {
        theCorrectionIsRejected();
        assertThat(common.response().<String>path("detail")).contains(message);
    }

    @Then("the recorded times of the trip {string} stay unchanged")
    public void theRecordedTimesStayUnchanged(String title) {
        Trip trip = tripSteps.trip(title);
        assertThat(trip.getActualStart()).isEqualTo(snapshot.getActualStart());
        assertThat(trip.getActualEnd()).isEqualTo(snapshot.getActualEnd());
    }

    @Then("the state and recorded times of the trip {string} stay unchanged")
    public void theStateAndRecordedTimesStayUnchanged(String title) {
        theRecordedTimesStayUnchanged(title);
        assertThat(stateOf(tripSteps.trip(title))).isEqualTo(stateOf(snapshot));
    }

    // ---------------------------------------------------------------------------------------------------------------

    private void changeState(String title, TripState state, String at) {
        snapshot = tripSteps.trip(title);
        common.setResponse(given().contentType(ContentType.JSON).body(Map.of("state", state.name(), "at", at))
                .when().put(COMPANY_TRIPS + "/" + snapshot.getId() + "/state"));
    }

    private void correct(String title, String start, String end) {
        snapshot = tripSteps.trip(title);
        Map<String, Object> body = new HashMap<>();
        if (!start.isEmpty()) {
            body.put("actualStart", start);
        }
        if (!end.isEmpty()) {
            body.put("actualEnd", end);
        }
        common.setResponse(given().contentType(ContentType.JSON).body(body)
                .when().put(COMPANY_TRIPS + "/" + snapshot.getId() + "/actual-times"));
    }

    private void setState(Vehicle vehicle, VehicleState state) {
        Vehicle saved = vehicles.findById(vehicle.getId()).orElseThrow();
        saved.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        vehicles.save(saved);
    }

    private TripState stateOf(Trip trip) {
        return tripStatuses.findById(trip.getStatus().getId()).orElseThrow().getStatus();
    }
}
