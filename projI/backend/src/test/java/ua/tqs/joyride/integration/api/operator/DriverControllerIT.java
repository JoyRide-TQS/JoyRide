package ua.tqs.joyride.integration.api.operator;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.support.TestCurrentUserConfiguration;
import ua.tqs.joyride.support.TestCurrentUserProvider;

/**
 * REST API of driver registration (SCRUM-53): /api/v1/drivers, scoped to the operator's company (BR3), with a
 * licence number registered once per company and no expired licence (BR34). "Today" is 2026-11-22 in Lisbon.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class, DriverControllerIT.FixedClock.class})
class DriverControllerIT {

    private static final String DRIVERS = "/api/v1/drivers";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 22);

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClock {

        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-11-22T12:00:00Z"), ClockConfig.PLATFORM_ZONE);
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestCurrentUserProvider currentUser;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private DriverRepository drivers;

    @Autowired
    private UserRepository users;

    private Company companyA;
    private Company companyB;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.requestSpecification = new RequestSpecBuilder()
            .addHeader("Authorization", "Bearer " + TestCurrentUserProvider.BEARER_TOKEN).build();
        companyA = companies.save(TestData.company());
        companyB = companies.save(TestData.company());
        currentUser.logInAsOperatorOf(companyA.getId());
    }

    @AfterEach
    void tearDown() {
        RestAssured.reset();
        currentUser.logOut();
        drivers.deleteAllInBatch();
        companies.deleteAllInBatch();
    }

    @Test
    void registersADriverInTheOperatorsCompany() { // AC1
        Response response = register(registration());
        String id = response.then().statusCode(201)
                .body("id", notNullValue())
                .body("firstName", equalTo("Ana"))
                .body("lastName", equalTo("Sample"))
                .body("licenceNumber", equalTo("AV-123456"))
                .body("licenceCategories", contains("B", "D"))
                .body("licenceExpiry", equalTo("2030-12-31"))
                .body("licenceExpired", equalTo(false))
            .extract().path("id");

        assertThat(response.header("Location")).endsWith(DRIVERS + "/" + id);
        Driver saved = drivers.findById(UUID.fromString(id)).orElseThrow();
        assertThat(saved.getCompany().getId()).isEqualTo(companyA.getId());
    }

    @Test
    void aRegisteredDriverAppearsInItsCompanysList() { // AC1
        register(registration()).then().statusCode(201);

        given().when().get(DRIVERS)
            .then().statusCode(200)
                .body("licenceNumber", contains("AV-123456"))
                .body("[0].firstName", equalTo("Ana"))
                .body("[0].lastName", equalTo("Sample"));
    }

    @Test
    void trimsTheNamesAndStoresTheLicenceNumberInUpperCase() {
        Map<String, Object> body = registration();
        body.put("firstName", "  Ana ");
        body.put("lastName", " Sample ");
        body.put("licenceNumber", "  av-123456 ");

        register(body).then().statusCode(201)
            .body("firstName", equalTo("Ana"))
            .body("lastName", equalTo("Sample"))
            .body("licenceNumber", equalTo("AV-123456"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"firstName", "lastName", "licenceNumber", "licenceCategories", "licenceExpiry"})
    void refusesARegistrationWithoutARequiredFieldAndNamesIt(String field) { // AC2
        Map<String, Object> body = registration();
        body.remove(field);

        register(body).then().statusCode(400).contentType(PROBLEM_JSON)
            .body("errors", hasKey(field));
        assertThat(drivers.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"firstName", "lastName", "licenceNumber"})
    void refusesABlankTextField(String field) { // AC2
        Map<String, Object> body = registration();
        body.put(field, "   ");

        register(body).then().statusCode(400).contentType(PROBLEM_JSON)
            .body("errors", hasKey(field));
        assertThat(drivers.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"pesados", "b", "E"})
    void refusesALicenceCategoryOutsideThePlatformsListAndNamesTheField(String category) { // AC3
        Map<String, Object> body = registration();
        body.put("licenceCategories", List.of("D", category));

        register(body).then().statusCode(400).contentType(PROBLEM_JSON)
            .body("errors", hasKey("licenceCategories"));
        assertThat(drivers.count()).isZero();
    }

    @Test
    void refusesARegistrationWithoutAnyLicenceCategory() { // AC2: a driver holds at least one (SCRUM-56)
        Map<String, Object> body = registration();
        body.put("licenceCategories", List.of());

        register(body).then().statusCode(400).contentType(PROBLEM_JSON)
            .body("errors", hasKey("licenceCategories"));
        assertThat(drivers.count()).isZero();
    }

    @Test
    void keepsEachLicenceCategoryOnceInThePlatformsOrder() { // SCRUM-56: a driver may hold several
        Map<String, Object> body = registration();
        body.put("licenceCategories", List.of("D", "A", "D", "B"));

        register(body).then().statusCode(201).body("licenceCategories", contains("A", "B", "D"));
    }

    @ParameterizedTest
    @EnumSource(LicenceCategory.class)
    void acceptsEveryLicenceCategoryOfThePlatform(LicenceCategory category) { // AC3
        Map<String, Object> body = registration();
        body.put("licenceCategories", List.of(category.name()));

        register(body).then().statusCode(201).body("licenceCategories", contains(category.name()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"AV-123456", "av-123456", " AV-123456 "})
    void refusesALicenceNumberAlreadyRegisteredInTheCompany(String licenceNumber) { // AC4, BR34
        register(registration()).then().statusCode(201);
        Map<String, Object> body = registration();
        body.put("firstName", "Rui");
        body.put("licenceNumber", licenceNumber);

        register(body).then().statusCode(409).contentType(PROBLEM_JSON)
            .body("detail", containsString("already registered"));
        assertThat(drivers.count()).isEqualTo(1);
    }

    @Test
    void acceptsALicenceNumberRegisteredInAnotherCompany() { // AC5, BR34
        currentUser.logInAsOperatorOf(companyB.getId());
        register(registration()).then().statusCode(201);
        currentUser.logInAsOperatorOf(companyA.getId());

        String id = register(registration()).then().statusCode(201).extract().path("id");

        assertThat(drivers.findById(UUID.fromString(id)).orElseThrow().getCompany().getId())
                .isEqualTo(companyA.getId());
    }

    @Test
    void refusesALicenceThatExpiredYesterday() { // AC6, BR34
        Map<String, Object> body = registration();
        body.put("licenceExpiry", TODAY.minusDays(1).toString());

        register(body).then().statusCode(422).contentType(PROBLEM_JSON)
            .body("detail", containsString("expired"));
        assertThat(drivers.count()).isZero();
    }

    @Test
    void acceptsALicenceThatExpiresToday() { // AC7, BR34
        Map<String, Object> body = registration();
        body.put("licenceExpiry", TODAY.toString());

        register(body).then().statusCode(201)
            .body("licenceExpiry", equalTo("2026-11-22"))
            .body("licenceExpired", equalTo(false));
    }

    @Test
    void refusesAnExpiryDateThatIsNotADate() {
        Map<String, Object> body = registration();
        body.put("licenceExpiry", "31/12/2030");

        register(body).then().statusCode(400).contentType(PROBLEM_JSON);
        assertThat(drivers.count()).isZero();
    }

    @Test
    void listsOnlyTheDriversOfTheOperatorsCompanySortedByName() { // AC8, BR3
        drivers.save(driver(companyA, "Rui", "Sample", "AV-000001", TODAY.plusYears(1)));
        drivers.save(driver(companyA, "Eva", "Example", "AV-000002", TODAY.plusYears(1)));
        drivers.save(driver(companyB, "Ivo", "Abacus", "PT-000001", TODAY.plusYears(1)));

        given().when().get(DRIVERS)
            .then().statusCode(200)
                .body("licenceNumber", contains("AV-000002", "AV-000001"));
    }

    @Test
    void listMarksTheLicencesThatHaveExpiredSinceRegistration() {
        drivers.save(driver(companyA, "Eva", "Example", "AV-000001", TODAY.minusDays(1)));
        drivers.save(driver(companyA, "Rui", "Sample", "AV-000002", TODAY));

        given().when().get(DRIVERS)
            .then().statusCode(200)
                .body("licenceExpired", contains(true, false));
    }

    @Test
    void showsADriverOfTheOperatorsCompany() {
        String id = register(registration()).then().statusCode(201).extract().path("id");

        given().when().get(DRIVERS + "/" + id)
            .then().statusCode(200).body("id", equalTo(id)).body("licenceNumber", equalTo("AV-123456"));
    }

    @Test
    void refusesToShowADriverOfAnotherCompany() { // AC9, BR3
        Driver theirs = drivers.save(driver(companyB, "Ivo", "Abacus", "PT-000001", TODAY.plusYears(1)));

        given().when().get(DRIVERS + "/" + theirs.getId())
            .then().statusCode(403).contentType(PROBLEM_JSON).body("title", equalTo("Access denied"));
    }

    @Test
    void aDriverThatDoesNotExistIsNotFound() {
        given().when().get(DRIVERS + "/" + UUID.randomUUID())
            .then().statusCode(404).contentType(PROBLEM_JSON);
    }

    @Test
    void registeringADriverCreatesNoUserAccountOrCredentials() { // AC10
        long usersBefore = users.count();

        register(registration()).then().statusCode(201)
            .body("$", not(hasKey("email")))
            .body("$", not(hasKey("username")))
            .body("$", not(hasKey("password")))
            .body("$", not(hasKey("userId")));

        assertThat(users.count()).isEqualTo(usersBefore);
    }

    @Test
    void refusesARequestWithoutALoggedInUser() {
        currentUser.logOut();

        given().when().get(DRIVERS)
            .then().statusCode(401).contentType(PROBLEM_JSON);
        register(registration()).then().statusCode(401);
        assertThat(drivers.count()).isZero();
    }

    private static Response register(Map<String, Object> body) {
        return given().contentType(ContentType.JSON).body(body).when().post(DRIVERS);
    }

    /** A valid registration: B and D licences valid until 2030. */
    private static Map<String, Object> registration() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("firstName", "Ana");
        body.put("lastName", "Sample");
        body.put("licenceNumber", "AV-123456");
        body.put("licenceCategories", List.of("B", "D"));
        body.put("licenceExpiry", "2030-12-31");
        return body;
    }

    private static Driver driver(Company company, String firstName, String lastName, String licenceNumber,
            LocalDate expiry) {
        Driver driver = TestData.driver(company);
        driver.setFname(firstName);
        driver.setLname(lastName);
        driver.setLicenceNumber(licenceNumber);
        driver.setLicenceExpiry(expiry);
        return driver;
    }
}
