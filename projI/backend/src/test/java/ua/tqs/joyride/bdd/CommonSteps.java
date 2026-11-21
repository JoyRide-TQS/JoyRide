package ua.tqs.joyride.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.Jwt;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.response.Response;

import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.support.KeycloakTokens;

/**
 * Steps shared by every feature: companies, logging in as an operator and refused requests. Other step
 * classes get this one injected (one instance per scenario) to share the companies and the last response.
 * Logging in creates the operator's JoyRide account and sends an access token "issued by Keycloak" with every
 * request, so the requests go through the real security chain and {@code KeycloakCurrentUserProvider}.
 */
public class CommonSteps {

    /** The company of "I am logged in as an operator", when the scenario does not name one. */
    static final String MY_COMPANY = "My Company";

    @LocalServerPort
    private int port;

    private final CucumberSpringConfiguration.IssuedTokens issuedTokens;
    private final UserRepository users;
    private final OperatorRepository operators;
    private final CompanyRepository companies;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final MaintenanceTicketRepository tickets;

    private final Map<String, Company> companiesByName = new HashMap<>();
    private Company loggedInCompany;
    private UUID operatorUserId;
    private Response response;

    public CommonSteps(CucumberSpringConfiguration.IssuedTokens issuedTokens, UserRepository users,
            OperatorRepository operators, CompanyRepository companies, HubRepository hubs,
            VehicleRepository vehicles, MaintenanceTicketRepository tickets) {
        this.issuedTokens = issuedTokens;
        this.users = users;
        this.operators = operators;
        this.companies = companies;
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.tickets = tickets;
    }

    @Before
    public void setUp() {
        RestAssured.port = port;
    }

    @After
    public void tearDown() {
        RestAssured.reset();
        tickets.deleteAllInBatch();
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
        company(first);
        company(second);
    }

    @Given("I am logged in as an operator")
    public void iAmLoggedInAsAnOperator() {
        iAmLoggedInAsAnOperatorOf(MY_COMPANY);
    }

    @Given("I am logged in as an operator of {string}")
    public void iAmLoggedInAsAnOperatorOf(String name) {
        loggedInCompany = company(name);
        User user = users.save(TestData.user());
        Operator operator = new Operator();
        operator.setUser(user);
        operator.setCompany(loggedInCompany);
        operators.save(operator);
        operatorUserId = user.getId();

        Jwt token = KeycloakTokens.accessToken(user.getExternalId(), user.getExternalId() + "@example.test",
                KeycloakTokens.ADULT_BIRTH_DATE, "OPERATOR");
        issuedTokens.add(token);
        RestAssured.requestSpecification = new RequestSpecBuilder()
                .addHeader("Authorization", "Bearer " + token.getTokenValue()).build();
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

    /** The company with this name, created the first time a scenario mentions it. */
    Company company(String name) {
        return companiesByName.computeIfAbsent(name, key -> {
            Company company = TestData.company();
            company.setName(key);
            return companies.save(company);
        });
    }

    Company loggedInCompany() {
        return loggedInCompany;
    }

    Response response() {
        return response;
    }

    void setResponse(Response response) {
        this.response = response;
    }
}
