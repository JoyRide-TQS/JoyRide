package ua.tqs.joyride.bdd;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.Jwt;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.support.KeycloakTokens;

/**
 * Steps of hub_management.feature (SCRUM-50). They drive the REST API, like the web UI will, with an access
 * token "issued by Keycloak" for an operator whose JoyRide account already exists.
 */
public class HubSteps {

    private static final String HUBS = "/api/v1/hubs";

    @LocalServerPort
    private int port;

    private final CucumberSpringConfiguration.IssuedTokens issuedTokens;
    private final UserRepository users;
    private final OperatorRepository operators;
    private final CompanyRepository companies;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;

    private final Map<String, Company> companiesByName = new HashMap<>();
    private final Map<String, UUID> hubIdsByName = new HashMap<>();
    private UUID operatorUserId;
    private Response response;

    public HubSteps(CucumberSpringConfiguration.IssuedTokens issuedTokens, UserRepository users,
            OperatorRepository operators, CompanyRepository companies, HubRepository hubs,
            VehicleRepository vehicles) {
        this.issuedTokens = issuedTokens;
        this.users = users;
        this.operators = operators;
        this.companies = companies;
        this.hubs = hubs;
        this.vehicles = vehicles;
    }

    @Before
    public void setUp() {
        RestAssured.port = port;
    }

    @After
    public void tearDown() {
        RestAssured.reset();
        vehicles.deleteAllInBatch();
        hubs.deleteAllInBatch();
        if (operatorUserId != null) {
            operators.deleteById(operatorUserId);
            users.deleteById(operatorUserId);
        }
        companies.deleteAllInBatch();
    }

    @Given("the companies {string} and {string} exist")
    public void theCompaniesExist(String first, String second) {
        for (String name : List.of(first, second)) {
            Company company = TestData.company();
            company.setName(name);
            companiesByName.put(name, companies.save(company));
        }
    }

    @Given("I am logged in as an operator of {string}")
    public void iAmLoggedInAsAnOperatorOf(String company) {
        User user = users.save(TestData.user());
        Operator operator = new Operator();
        operator.setUser(user);
        operator.setCompany(companiesByName.get(company));
        operators.save(operator);
        operatorUserId = user.getId();

        Jwt token = KeycloakTokens.accessToken(user.getExternalId(), user.getExternalId() + "@example.test",
                KeycloakTokens.ADULT_BIRTH_DATE, "OPERATOR");
        issuedTokens.add(token);
        RestAssured.requestSpecification = new RequestSpecBuilder()
                .addHeader("Authorization", "Bearer " + token.getTokenValue()).build();
    }

    @Given("{string} has a hub {string} with a maximum of {int} vehicles, open from {string} to {string}")
    public void companyHasAHub(String company, String name, int maxVehicles, String opening, String closing) {
        Hub hub = TestData.hub(companiesByName.get(company), null);
        hub.setName(name);
        hub.setMaxVehicles(maxVehicles);
        hub.setOpeningHours(LocalTime.parse(opening));
        hub.setClosingHours(LocalTime.parse(closing));
        hubIdsByName.put(name, hubs.save(hub).getId());
    }

    @Given("the hub {string} stores {int} vehicles")
    public void theHubStoresVehicles(String name, int count) {
        Hub hub = hubs.findById(hubIdsByName.get(name)).orElseThrow();
        for (int i = 0; i < count; i++) {
            vehicles.save(TestData.vehicle(hub.getCompany(), hub));
        }
    }

    @When("^I register a hub \"([^\"]*)\" at \"([^\"]*)\" \\(latitude (-?\\d+\\.\\d+), longitude (-?\\d+\\.\\d+)\\) "
            + "with a maximum of (\\d+) vehicles, open from \"([^\"]*)\" to \"([^\"]*)\"$")
    public void iRegisterAHub(String name, String address, String latitude, String longitude, String maxVehicles,
            String opening, String closing) {
        response = given().contentType(ContentType.JSON)
                .body(hubJson(name, address, latitude, longitude, maxVehicles, opening, closing))
                .when().post(HUBS);
        if (response.statusCode() == 201) {
            hubIdsByName.put(name, UUID.fromString(response.path("id")));
        }
    }

    @When("^I change the hub \"([^\"]*)\" to \"([^\"]*)\" at \"([^\"]*)\" \\(latitude (-?\\d+\\.\\d+), "
            + "longitude (-?\\d+\\.\\d+)\\) with a maximum of (\\d+) vehicles, open from \"([^\"]*)\" to \"([^\"]*)\"$")
    public void iChangeTheHub(String current, String name, String address, String latitude, String longitude,
            String maxVehicles, String opening, String closing) {
        UUID id = hubIdsByName.get(current);
        response = put(id, hubJson(name, address, latitude, longitude, maxVehicles, opening, closing));
        hubIdsByName.put(name, id);
    }

    @When("I change the maximum number of vehicles of the hub {string} to {int}")
    public void iChangeTheMaximum(String name, int maxVehicles) {
        Hub hub = hubs.findById(hubIdsByName.get(name)).orElseThrow();
        response = put(hub.getId(), hubJson(hub, maxVehicles, hub.getOpeningHours(), hub.getClosingHours()));
    }

    @When("I change the opening hours of the hub {string} to {string} to {string}")
    public void iChangeTheOpeningHours(String name, String opening, String closing) {
        Hub hub = hubs.findById(hubIdsByName.get(name)).orElseThrow();
        response = put(hub.getId(),
                hubJson(hub, hub.getMaxVehicles(), LocalTime.parse(opening), LocalTime.parse(closing)));
    }

    @When("I view the hub {string}")
    public void iViewTheHub(String name) {
        response = given().when().get(HUBS + "/" + hubIdsByName.get(name));
    }

    @Then("the hub is created and linked to {string}")
    public void theHubIsCreatedAndLinkedTo(String company) {
        assertThat(response.statusCode()).isEqualTo(201);
        Hub hub = hubs.findById(UUID.fromString(response.path("id"))).orElseThrow();
        assertThat(hub.getCompany().getId()).isEqualTo(companiesByName.get(company).getId());
    }

    @Then("{string} appears in my company's list of hubs")
    public void appearsInMyCompanysListOfHubs(String name) {
        List<String> names = given().when().get(HUBS).then().statusCode(200).extract().path("name");
        assertThat(names).contains(name);
    }

    @Then("the hub {string} has the address {string}, a maximum of {int} vehicles and is open from {string} to {string}")
    public void theHubHas(String name, String address, int maxVehicles, String opening, String closing) {
        assertThat(response.statusCode()).isEqualTo(200);
        Hub hub = hubs.findById(hubIdsByName.get(name)).orElseThrow();
        assertThat(hub.getName()).isEqualTo(name);
        assertThat(hub.getAddress()).isEqualTo(address);
        assertThat(hub.getMaxVehicles()).isEqualTo(maxVehicles);
        assertThat(hub.getOpeningHours()).isEqualTo(LocalTime.parse(opening));
        assertThat(hub.getClosingHours()).isEqualTo(LocalTime.parse(closing));
    }

    @Then("the request is refused with {int}")
    public void theRequestIsRefusedWith(int status) {
        assertThat(response.statusCode()).isEqualTo(status);
    }

    @Then("the request is refused with {int} and the message {string}")
    public void theRequestIsRefusedWithTheMessage(int status, String message) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.<String>path("detail")).isEqualTo(message);
    }

    @Then("the hub {string} still has a maximum of {int} vehicles")
    public void theHubStillHasAMaximumOf(String name, int maxVehicles) {
        assertThat(hubs.findById(hubIdsByName.get(name)).orElseThrow().getMaxVehicles()).isEqualTo(maxVehicles);
    }

    @Then("the hub {string} is still open from {string} to {string}")
    public void theHubIsStillOpenFrom(String name, String opening, String closing) {
        theHubIsOpenFrom(name, opening, closing);
    }

    @Then("the hub {string} is open from {string} to {string}")
    public void theHubIsOpenFrom(String name, String opening, String closing) {
        Hub hub = hubs.findById(hubIdsByName.get(name)).orElseThrow();
        assertThat(hub.getOpeningHours()).isEqualTo(LocalTime.parse(opening));
        assertThat(hub.getClosingHours()).isEqualTo(LocalTime.parse(closing));
    }

    private static Response put(UUID id, String body) {
        return given().contentType(ContentType.JSON).body(body).when().put(HUBS + "/" + id);
    }

    private static String hubJson(Hub hub, int maxVehicles, LocalTime opening, LocalTime closing) {
        return hubJson(hub.getName(), hub.getAddress(), hub.getLatitude().toPlainString(),
                hub.getLongitude().toPlainString(), String.valueOf(maxVehicles), opening.toString(),
                closing.toString());
    }

    private static String hubJson(String name, String address, String latitude, String longitude,
            String maxVehicles, String opening, String closing) {
        return """
            {"name": "%s", "address": "%s", "latitude": %s, "longitude": %s,
            "maxVehicles": %s, "openingHours": "%s", "closingHours": "%s"}
            """.formatted(name, address, latitude, longitude, maxVehicles, opening, closing);
    }
}
