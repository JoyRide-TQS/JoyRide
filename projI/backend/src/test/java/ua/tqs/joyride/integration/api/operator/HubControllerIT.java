package ua.tqs.joyride.integration.api.operator;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.notNullValue;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.support.TestCurrentUserConfiguration;
import ua.tqs.joyride.support.TestCurrentUserProvider;

/**
 * REST API of hub management (SCRUM-50): /api/v1/hubs, scoped to the operator's company.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class})
class HubControllerIT {

    private static final String HUBS = "/api/v1/hubs";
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
        vehicles.deleteAllInBatch();
        hubs.deleteAllInBatch();
        companies.deleteAllInBatch();
    }

    @Test
    void registersAHubInTheOperatorsCompany() {
        Response response = given().contentType(ContentType.JSON).body(hubJson("Aveiro Hub", 10, "09:00", "19:00"))
            .when().post(HUBS);
        String id = response.then().statusCode(201)
                .body("id", notNullValue())
                .body("name", equalTo("Aveiro Hub"))
                .body("address", equalTo("1 Synthetic Street"))
                .body("latitude", equalTo(40.6406f))
                .body("longitude", equalTo(-8.6538f))
                .body("maxVehicles", equalTo(10))
                .body("openingHours", equalTo("09:00"))
                .body("closingHours", equalTo("19:00"))
            .extract().path("id");

        assertThat(response.header("Location")).endsWith(HUBS + "/" + id);
        Hub saved = hubs.findById(UUID.fromString(id)).orElseThrow();
        assertThat(saved.getCompany().getId()).isEqualTo(companyA.getId());
    }

    @Test
    void aRegisteredHubAppearsOnlyInItsCompanysList() {
        createHub("Aveiro Hub", 10, "09:00", "19:00");

        given().when().get(HUBS)
            .then().statusCode(200).body("name", contains("Aveiro Hub"));

        currentUser.logInAsOperatorOf(companyB.getId());
        given().when().get(HUBS)
            .then().statusCode(200).body("size()", equalTo(0));
    }

    @Test
    void showsAHubOfTheOperatorsCompany() {
        String id = createHub("Aveiro Hub", 10, "09:00", "19:00");

        given().when().get(HUBS + "/" + id)
            .then().statusCode(200).body("id", equalTo(id)).body("name", equalTo("Aveiro Hub"));
    }

    @Test
    void editsAHubOfTheOperatorsCompany() {
        String id = createHub("Aveiro Hub", 10, "09:00", "19:00");

        given().contentType(ContentType.JSON).body(hubJson("Ilhavo Hub", 12, "08:30", "20:00"))
            .when().put(HUBS + "/" + id)
            .then().statusCode(200)
                .body("id", equalTo(id))
                .body("name", equalTo("Ilhavo Hub"))
                .body("maxVehicles", equalTo(12))
                .body("openingHours", equalTo("08:30"))
                .body("closingHours", equalTo("20:00"));

        given().when().get(HUBS + "/" + id)
            .then().statusCode(200).body("name", equalTo("Ilhavo Hub"));
    }

    @Test
    void refusesToShowAHubOfAnotherCompany() {
        String id = createHub("Aveiro Hub", 10, "09:00", "19:00");
        currentUser.logInAsOperatorOf(companyB.getId());

        given().when().get(HUBS + "/" + id)
            .then().statusCode(403).contentType(PROBLEM_JSON).body("title", equalTo("Access denied"));
    }

    @Test
    void refusesToEditAHubOfAnotherCompanyAndLeavesItUnchanged() {
        String id = createHub("Aveiro Hub", 10, "09:00", "19:00");
        currentUser.logInAsOperatorOf(companyB.getId());

        given().contentType(ContentType.JSON).body(hubJson("Taken Hub", 1, "10:00", "11:00"))
            .when().put(HUBS + "/" + id)
            .then().statusCode(403).contentType(PROBLEM_JSON);

        Hub unchanged = hubs.findById(UUID.fromString(id)).orElseThrow();
        assertThat(unchanged.getName()).isEqualTo("Aveiro Hub");
        assertThat(unchanged.getMaxVehicles()).isEqualTo(10);
    }

    @Test
    void aHubThatDoesNotExistIsNotFound() {
        given().when().get(HUBS + "/" + UUID.randomUUID())
            .then().statusCode(404).contentType(PROBLEM_JSON);
    }

    @Test
    void refusesAnInvalidHubAndListsTheInvalidFields() {
        String invalid = """
            {"name": " ", "address": "1 Synthetic Street", "latitude": 91, "longitude": -181,
            "maxVehicles": 0, "openingHours": null, "closingHours": "19:00"}
            """;

        given().contentType(ContentType.JSON).body(invalid)
            .when().post(HUBS)
            .then().statusCode(400).contentType(PROBLEM_JSON)
                .body("errors", hasKey("name"))
                .body("errors", hasKey("latitude"))
                .body("errors", hasKey("longitude"))
                .body("errors", hasKey("maxVehicles"))
                .body("errors", hasKey("openingHours"));

        assertThat(hubs.count()).isZero();
    }

    @Test
    void refusesOpeningTimeEqualToClosingTimeAndKeepsThePreviousHours() {
        String id = createHub("Aveiro Hub", 10, "09:00", "19:00");

        given().contentType(ContentType.JSON).body(hubJson("Aveiro Hub", 10, "10:00", "10:00"))
            .when().put(HUBS + "/" + id)
            .then().statusCode(422).contentType(PROBLEM_JSON)
                .body("detail", equalTo("The opening time must be different from the closing time."));

        given().when().get(HUBS + "/" + id)
            .then().body("openingHours", equalTo("09:00")).body("closingHours", equalTo("19:00"));
    }

    @Test
    void acceptsOpeningHoursThatCrossMidnight() {
        given().contentType(ContentType.JSON).body(hubJson("Night Hub", 10, "19:00", "02:00"))
            .when().post(HUBS)
            .then().statusCode(201).body("openingHours", equalTo("19:00")).body("closingHours", equalTo("02:00"));
    }

    @Test
    void refusesANameAlreadyUsedInTheCompany() {
        createHub("Aveiro Hub", 10, "09:00", "19:00");

        given().contentType(ContentType.JSON).body(hubJson("AVEIRO HUB", 5, "09:00", "19:00"))
            .when().post(HUBS)
            .then().statusCode(409).contentType(PROBLEM_JSON);
    }

    @Test
    void refusesLoweringTheMaximumBelowTheVehiclesInTheHub() {
        String id = createHub("Aveiro Hub", 10, "09:00", "19:00");
        Hub hub = hubs.findById(UUID.fromString(id)).orElseThrow();
        vehicles.save(TestData.vehicle(companyA, hub));
        vehicles.save(TestData.vehicle(companyA, hub));

        given().contentType(ContentType.JSON).body(hubJson("Aveiro Hub", 1, "09:00", "19:00"))
            .when().put(HUBS + "/" + id)
            .then().statusCode(422).contentType(PROBLEM_JSON);

        assertThat(hubs.findById(hub.getId()).orElseThrow().getMaxVehicles()).isEqualTo(10);
    }

    @Test
    void refusesARequestWithoutALoggedInUser() {
        currentUser.logOut();

        given().when().get(HUBS)
            .then().statusCode(401).contentType(PROBLEM_JSON);
    }

    private String createHub(String name, int maxVehicles, String opening, String closing) {
        return given().contentType(ContentType.JSON).body(hubJson(name, maxVehicles, opening, closing))
            .when().post(HUBS)
            .then().statusCode(201)
            .extract().path("id");
    }

    static String hubJson(String name, int maxVehicles, String opening, String closing) {
        return """
            {"name": "%s", "address": "1 Synthetic Street", "latitude": 40.640600, "longitude": -8.653800,
            "maxVehicles": %d, "openingHours": "%s", "closingHours": "%s"}
            """.formatted(name, maxVehicles, opening, closing);
    }
}
