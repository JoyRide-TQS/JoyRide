package ua.tqs.joyride.bdd.tourist;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ua.tqs.joyride.bdd.CommonSteps;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.support.MutableClock;

/**
 * Steps of tourist/report_vehicle_problem.feature (SCRUM-65). They drive the REST API, like the web UI: the tourist
 * reports with {@code POST /api/v1/bookings/{id}/problem-reports} (only a {@code description}; the vehicle is the one
 * of the booking's trip), and the operators of the vehicle's company read the reports at
 * {@code GET /api/v1/problem-reports}, with the vehicle, the trip and the booking's code, and nothing about who the
 * tourist is.
 * Saved data is deleted by {@link #deleteReports()} and {@link CommonSteps#tearDown()}.
 */
public class ReportProblemSteps {

    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String REPORTS = "/api/v1/problem-reports";

    private static final String COMPANY = "Ria Tours";
    private static final String OTHER_COMPANY = "Tuk Aveiro";
    private static final String TRIP_TITLE = "Ria at dawn";
    private static final String DESCRIPTION = "The left door does not close";

    private static final BigDecimal PRICE = new BigDecimal("20.00");
    private static final int SEATS_LEFT = 10;
    private static final Duration TRIP_STARTS_IN = Duration.ofDays(3);
    private static final Duration TRIP_LENGTH = Duration.ofHours(1);

    private final CommonSteps common;
    private final TripSearchSteps tripSearch;
    private final MutableClock clock;
    private final JdbcTemplate jdbc;

    private Trip trip;
    private String bookingId;
    private Response report;

    public ReportProblemSteps(CommonSteps common, TripSearchSteps tripSearch, MutableClock clock, JdbcTemplate jdbc) {
        this.common = common;
        this.tripSearch = tripSearch;
        this.clock = clock;
        this.jdbc = jdbc;
    }

    /** Payments and reports point to bookings, and reports to vehicles: before CommonSteps' clean-up. */
    @After(value = "@SCRUM-65", order = 20000)
    public void deleteReports() {
        jdbc.update("delete from payment_alloc");
        jdbc.update("delete from payment");
        jdbc.update("delete from problem_report");
    }

    // ----- Given -----

    @Given("I booked a trip that uses the vehicle")
    public void iBookedATripThatUsesTheVehicle() {
        bookAndPayATrip();
    }

    @Given("it's COMPLETED")
    public void itsCompleted() {
        completeTheTrip();
    }

    // ----- When -----

    @When("I submit a report with a description")
    public void iSubmitAReportWithADescription() {
        report = sendReport();
    }

    /** The other tourist's booking is paid and completed, so it is refused only because it is not mine. */
    @When("I report a vehicle of a trip I never booked")
    public void iReportAVehicleOfATripINeverBooked() {
        RequestSpecification me = RestAssured.requestSpecification;
        common.iAmNotLoggedIn(); // or the next login would send both tokens
        common.iAmLoggedInAsATourist();
        bookAndPayATrip();
        completeTheTrip();
        RestAssured.requestSpecification = me;

        report = sendReport();
    }

    // ----- Then -----

    @Then("the report is saved, linked to the vehicle and my booking")
    public void theReportIsSavedLinkedToTheVehicleAndMyBooking() {
        assertStatus(report, 201);
        Map<String, Object> saved = jdbc.queryForMap(
                "select booking_id, vehicle_id, description from problem_report where id = ?",
                UUID.fromString(report.path("id")));
        assertThat(saved)
                .containsEntry("booking_id", UUID.fromString(bookingId))
                .containsEntry("vehicle_id", trip.getVehicle().getId())
                .containsEntry("description", DESCRIPTION);
    }

    /** BR3: the operators of the other companies don't see it. */
    @Then("the operator of the vehicle’s company can see it")
    public void theOperatorOfTheVehiclesCompanyCanSeeIt() {
        String reportId = report.path("id");

        logInAsOperatorOf(COMPANY);
        List<Map<String, Object>> listed = listedReports();
        assertThat(listed).singleElement().satisfies(seen -> assertThat(seen)
                .containsEntry("id", reportId)
                .containsEntry("vehicleId", trip.getVehicle().getId().toString())
                .containsEntry("vehicleCode", trip.getVehicle().getCode())
                .containsEntry("bookingCode", bookingCode())
                .containsEntry("tripTitle", TRIP_TITLE)
                .containsEntry("description", DESCRIPTION));

        logInAsOperatorOf(OTHER_COMPANY);
        assertThat(listedReports()).as("reports seen by another company").isEmpty();
    }

    @Then("it’s refused with a {int}")
    public void itsRefusedWithA(int status) {
        assertStatus(report, status);
        assertThat(jdbc.queryForObject("select count(*) from problem_report", Integer.class))
                .as("saved reports").isZero();
    }

    // ----- Helpers -----

    /** One seat on a new trip, booked and paid (CONFIRMED) by whoever is logged in. */
    private void bookAndPayATrip() {
        trip = tripSearch.scheduledTrip(TRIP_TITLE, COMPANY, VehicleCategory.MOLICEIRO,
                clock.instant().plus(TRIP_STARTS_IN), clock.instant().plus(TRIP_STARTS_IN).plus(TRIP_LENGTH), PRICE,
                SEATS_LEFT);
        Response booking = given().contentType(ContentType.JSON)
                .body(Map.of("tripId", trip.getId().toString(), "seats", 1))
                .when().post(BOOKINGS);
        assertStatus(booking, 201);
        bookingId = booking.path("id");
        CancelSteps.pay(BOOKINGS + "/" + bookingId + "/payments");
    }

    /** Ending a trip is the operator's (SCRUM-57, with its own feature); here only the outcome matters. */
    private void completeTheTrip() {
        clock.setInstant(trip.getScheduledEnd());
        jdbc.update("""
                update trip set status_id = (select id from trip_status where status = 'COMPLETED'),
                    actual_start = ?, actual_end = ?
                where id = ?
                """, Timestamp.from(trip.getScheduledStart()), Timestamp.from(trip.getScheduledEnd()), trip.getId());
        jdbc.update("""
                update booking set status_id = (select id from booking_status where status = 'COMPLETED')
                where id = ?
                """, UUID.fromString(bookingId));
    }

    /** Logs out first: otherwise the requests would also carry the token of who was logged in. */
    private void logInAsOperatorOf(String company) {
        common.iAmNotLoggedIn();
        common.iAmLoggedInAsAnOperatorOf(company);
    }

    private Response sendReport() {
        return given().contentType(ContentType.JSON)
                .body(Map.of("description", DESCRIPTION))
                .when().post(BOOKINGS + "/" + bookingId + "/problem-reports");
    }

    private static List<Map<String, Object>> listedReports() {
        Response response = given().when().get(REPORTS);
        assertStatus(response, 200);
        return response.jsonPath().getList("$");
    }

    private String bookingCode() {
        return jdbc.queryForObject("select code from booking where id = ?", String.class, UUID.fromString(bookingId));
    }

    private static void assertStatus(Response response, int status) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(status);
    }
}
