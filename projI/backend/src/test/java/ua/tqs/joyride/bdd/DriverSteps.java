package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.support.MutableClock;

/**
 * Steps of driver_registration.feature (SCRUM-53). They drive the REST API, like the web UI does; logging in and
 * the companies are in {@link CommonSteps}. A registration not described by the step is a valid one: "Ana Sample",
 * licence number AV-123456, category D, valid until 2030-12-31.
 */
public class DriverSteps {

    private static final String DRIVERS = "/api/v1/drivers";

    private final CommonSteps common;
    private final DriverRepository drivers;
    private final UserRepository users;
    private final MutableClock clock;

    /** Licence numbers of the drivers a "Given" step saved, by company name. */
    private final Map<String, List<String>> licenceNumbersByCompany = new HashMap<>();
    private final Map<String, UUID> driverIdsByLicenceNumber = new HashMap<>();
    private long driversBeforeRegistration;
    private long usersBeforeRegistration;

    public DriverSteps(CommonSteps common, DriverRepository drivers, UserRepository users, MutableClock clock) {
        this.common = common;
        this.drivers = drivers;
        this.users = users;
        this.clock = clock;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Given
    // ---------------------------------------------------------------------------------------------------------------

    @Given("{string} has a driver with licence number {string}")
    public void companyHasADriver(String companyName, String licenceNumber) {
        Company company = common.company(companyName);
        Driver driver = TestData.driver(company);
        driver.setLicenceNumber(licenceNumber);
        driverIdsByLicenceNumber.put(licenceNumber, drivers.save(driver).getId());
        licenceNumbersByCompany.computeIfAbsent(companyName, name -> new ArrayList<>()).add(licenceNumber);
    }

    /** Midday of that day in Lisbon, the platform's time zone. */
    @Given("today is {word}")
    public void todayIs(String date) {
        clock.setInstant(LocalDate.parse(date).atTime(LocalTime.NOON).atZone(ClockConfig.PLATFORM_ZONE).toInstant());
    }

    // ---------------------------------------------------------------------------------------------------------------
    // When
    // ---------------------------------------------------------------------------------------------------------------

    /** The licence categories as a list, e.g. "B, D" (a driver may hold several, SCRUM-56). */
    @When("I register a driver {string} {string} with licence number {string}, licence categories {string} "
            + "and licence expiry date {word}")
    public void iRegisterADriver(String firstName, String lastName, String licenceNumber, String categories,
            String expiry) {
        Map<String, Object> body = registration();
        body.put("firstName", firstName);
        body.put("lastName", lastName);
        body.put("licenceNumber", licenceNumber);
        body.put("licenceCategories", Arrays.stream(categories.split(",")).map(String::strip).toList());
        body.put("licenceExpiry", expiry);
        register(body);
    }

    @When("I register a driver without the {word}")
    public void iRegisterADriverWithout(String field) {
        Map<String, Object> body = registration();
        body.remove(field);
        register(body);
    }

    @When("I register a driver with the licence category {string}")
    public void iRegisterADriverWithTheLicenceCategory(String category) {
        Map<String, Object> body = registration();
        body.put("licenceCategories", List.of(category));
        register(body);
    }

    @When("I register a/another driver with licence number {string}")
    public void iRegisterADriverWithLicenceNumber(String licenceNumber) {
        Map<String, Object> body = registration();
        body.put("licenceNumber", licenceNumber);
        register(body);
    }

    @When("I register a driver with licence expiry date {word}")
    public void iRegisterADriverWithLicenceExpiry(String expiry) {
        Map<String, Object> body = registration();
        body.put("licenceExpiry", expiry);
        register(body);
    }

    @When("I open my company's list of drivers")
    public void iOpenMyCompanysListOfDrivers() {
        common.setResponse(given().when().get(DRIVERS));
    }

    @When("I request the details of the driver with licence number {string}")
    public void iRequestTheDetailsOfTheDriver(String licenceNumber) {
        common.setResponse(given().when().get(DRIVERS + "/" + driverIdsByLicenceNumber.get(licenceNumber)));
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Then
    // ---------------------------------------------------------------------------------------------------------------

    @Then("the driver is created and linked to {string}")
    public void theDriverIsCreatedAndLinkedTo(String companyName) {
        assertThat(common.response().statusCode()).isEqualTo(201);
        UUID id = UUID.fromString(common.response().path("id"));
        Driver saved = drivers.findById(id).orElseThrow();
        assertThat(saved.getCompany().getId()).isEqualTo(common.company(companyName).getId());
    }

    @Then("{string} appears in my company's list of drivers")
    public void appearsInMyCompanysListOfDrivers(String fullName) {
        List<Map<String, Object>> listed = given().when().get(DRIVERS)
                .then().statusCode(200).extract().jsonPath().getList("$");
        assertThat(listed).extracting(driver -> driver.get("firstName") + " " + driver.get("lastName"))
                .contains(fullName);
    }

    @Then("the registration is refused")
    public void theRegistrationIsRefused() {
        assertThat(common.response().statusCode()).isBetween(400, 499);
        assertThat(drivers.count()).isEqualTo(driversBeforeRegistration);
    }

    @Then("I see an error saying the field {string} is required")
    public void iSeeAnErrorSayingTheFieldIsRequired(String field) {
        assertThat(common.response().statusCode()).isEqualTo(400);
        assertThat(common.response().<String>path("errors." + field)).isNotBlank();
    }

    @Then("I see an error saying the licence category is invalid")
    public void iSeeAnErrorSayingTheLicenceCategoryIsInvalid() {
        assertThat(common.response().statusCode()).isEqualTo(400);
        assertThat(common.response().<String>path("errors.licenceCategories")).isNotBlank();
    }

    @Then("I see an error saying the licence number is already registered")
    public void iSeeAnErrorSayingTheLicenceNumberIsAlreadyRegistered() {
        assertThat(common.response().statusCode()).isEqualTo(409);
        assertThat(common.response().<String>path("detail")).contains("already registered");
    }

    @Then("I see an error saying the licence has expired")
    public void iSeeAnErrorSayingTheLicenceHasExpired() {
        assertThat(common.response().statusCode()).isEqualTo(422);
        assertThat(common.response().<String>path("detail")).contains("expired");
    }

    @Then("I see only the drivers of {string}")
    public void iSeeOnlyTheDriversOf(String companyName) {
        assertThat(common.response().statusCode()).isEqualTo(200);
        assertThat(common.response().jsonPath().<String>getList("licenceNumber"))
                .containsExactlyInAnyOrderElementsOf(licenceNumbersByCompany.getOrDefault(companyName, List.of()));
    }

    @Then("no user account or login credentials are created for that driver")
    public void noUserAccountOrLoginCredentialsAreCreated() {
        assertThat(users.count()).isEqualTo(usersBeforeRegistration);
        Map<String, Object> created = common.response().jsonPath().getMap("$");
        assertThat(created).doesNotContainKeys("email", "username", "password", "userId");
    }

    // ---------------------------------------------------------------------------------------------------------------

    private void register(Map<String, Object> body) {
        driversBeforeRegistration = drivers.count();
        usersBeforeRegistration = users.count();
        common.setResponse(given().contentType(ContentType.JSON).body(body).when().post(DRIVERS));
    }

    private static Map<String, Object> registration() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("firstName", "Ana");
        body.put("lastName", "Sample");
        body.put("licenceNumber", "AV-123456");
        body.put("licenceCategories", List.of("D"));
        body.put("licenceExpiry", "2030-12-31");
        return body;
    }
}
