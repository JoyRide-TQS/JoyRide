package ua.tqs.joyride.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.config.HeaderConfig;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ua.tqs.joyride.entity.admin.Admin;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.admin.AdminRepository;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.support.KeycloakTokens;
import ua.tqs.joyride.support.MutableClock;

/**
 * Steps shared by every feature: the time, companies, logging in (as an operator, a tourist or an admin, or not at all)
 * and refused requests.
 * Other step classes get this one injected (one instance per scenario) to share the companies and the last response.
 * Logging in creates the user's JoyRide account and sends an access token "issued by Keycloak" with every
 * request, so the requests go through the real security chain and {@code KeycloakCurrentUserProvider}.
 * After each scenario, it deletes what the scenarios saved (children before parents, for the foreign keys).
 */
public class CommonSteps {

    /** The company of "I am logged in as an operator", when the scenario does not name one. */
    static final String MY_COMPANY = "My Company";

    @LocalServerPort
    private int port;

    private final CucumberSpringConfiguration.IssuedTokens issuedTokens;
    private final MutableClock clock;
    private final UserRepository users;
    private final OperatorRepository operators;
    private final TouristRepository tourists;
    private final AdminRepository admins;
    private final CompanyRepository companies;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final MaintenanceTicketRepository tickets;
    private final DriverRepository drivers;
    private final TripRepository trips;
    private final BookingRepository bookings;

    private final Map<String, Company> companiesByName = new HashMap<>();
    private final List<UUID> operatorUserIds = new ArrayList<>();
    private final List<UUID> touristUserIds = new ArrayList<>();
    private final List<UUID> adminUserIds = new ArrayList<>();
    private Company loggedInCompany;
    /** Keycloak id (the token's {@code sub}) of the logged-in user. */
    private String loggedInExternalId;
    private Response response;

    @SuppressWarnings("java:S107") // one repository per table to clean up after each scenario
    public CommonSteps(CucumberSpringConfiguration.IssuedTokens issuedTokens, MutableClock clock,
            UserRepository users, OperatorRepository operators, TouristRepository tourists, AdminRepository admins,
            CompanyRepository companies, HubRepository hubs, VehicleRepository vehicles,
            MaintenanceTicketRepository tickets, DriverRepository drivers, TripRepository trips,
            BookingRepository bookings) {
        this.issuedTokens = issuedTokens;
        this.clock = clock;
        this.users = users;
        this.operators = operators;
        this.tourists = tourists;
        this.admins = admins;
        this.companies = companies;
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.tickets = tickets;
        this.drivers = drivers;
        this.trips = trips;
        this.bookings = bookings;
    }

    @Before
    public void setUp() {
        RestAssured.port = port;
    }

    @After
    public void tearDown() {
        RestAssured.reset();
        clock.reset();
        bookings.deleteAllInBatch();
        trips.deleteAllInBatch();
        drivers.deleteAllInBatch();
        tickets.deleteAllInBatch();
        vehicles.deleteAllInBatch();
        hubs.deleteAllInBatch();
        operators.deleteAllById(operatorUserIds);
        tourists.deleteAllById(touristUserIds);
        admins.deleteAllById(adminUserIds);
        users.deleteAllById(operatorUserIds);
        users.deleteAllById(touristUserIds);
        users.deleteAllById(adminUserIds);
        companies.deleteAllInBatch();
    }

    @Given("it is {string}")
    public void itIs(String instant) {
        clock.setInstant(Instant.parse(instant));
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
        operatorUserIds.add(user.getId());
        sendTokenOf(user, "OPERATOR");
    }

    @Given("I am logged in as a tourist")
    public void iAmLoggedInAsATourist() {
        sendTokenOf(saveTourist(), "TOURIST");
    }

    @Given("I am logged in as an admin")
    public void iAmLoggedInAsAnAdmin() {
        User user = users.save(TestData.user());
        Admin admin = new Admin();
        admin.setUser(user);
        admins.save(admin);
        adminUserIds.add(user.getId());
        sendTokenOf(user, "ADMIN");
    }

    /** The following requests carry no access token. */
    @Given("I am not logged in")
    public void iAmNotLoggedIn() {
        RestAssured.requestSpecification = null;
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

    @Then("the request is refused with a {int} and a clear message")
    public void theRequestIsRefusedWithAClearMessage(int status) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.<String>path("detail")).isNotBlank();
    }

    @Then("the request is refused with a validation error")
    public void theRequestIsRefusedWithAValidationError() {
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.<Map<String, String>>path("errors")).isNotEmpty();
    }

    /** A refused request whose answer names the field that is missing or invalid. */
    @Then("I am told the field {string} is missing/invalid")
    public void iAmToldTheFieldIsMissingOrInvalid(String field) {
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.<String>path("errors." + field)).isNotBlank();
    }

    /** The company with this name, created the first time a scenario mentions it. */
    public Company company(String name) {
        return companiesByName.computeIfAbsent(name, key -> {
            Company company = TestData.company();
            company.setName(key);
            return companies.save(company);
        });
    }

    /** The company with this name, if the scenario created one; never creates it. */
    public Optional<Company> existingCompany(String name) {
        return Optional.ofNullable(companiesByName.get(name));
    }

    /**
     * A JoyRide user the application created during the scenario (e.g. an operator registered by the admin, SCRUM-48),
     * deleted with its operator profile after the scenario.
     */
    public void deleteOperatorUserAfterwards(UUID userId) {
        operatorUserIds.add(userId);
    }

    /** The value of the {@code Authorization} header of a user with this Keycloak id, email and role. */
    public String authorizationOf(String externalId, String email, String role) {
        Jwt token = KeycloakTokens.accessToken(externalId, email, KeycloakTokens.ADULT_BIRTH_DATE, role);
        issuedTokens.add(token);
        return "Bearer " + token.getTokenValue();
    }

    public String loggedInExternalId() {
        return loggedInExternalId;
    }

    public Company loggedInCompany() {
        return loggedInCompany;
    }

    public Response response() {
        return response;
    }

    /** The last response, after checking that it succeeded (200). */
    Response okResponse() {
        HttpAssertions.assertStatus(response, 200);
        return response;
    }

    public void setResponse(Response response) {
        this.response = response;
    }

    /**
     * Another tourist, besides the one logged in (e.g. two tourists booking at the same time): the value of the
     * {@code Authorization} header for their requests. The requests of the logged-in user are not changed.
     */
    public String anotherTouristAuthorization() {
        return "Bearer " + issueToken(saveTourist(), "TOURIST").getTokenValue();
    }

    /**
     * A request as another tourist: their token replaces the logged-in user's for this request only.
     */
    RequestSpecification asAnotherTourist() {
        return RestAssured.given()
                .config(RestAssured.config().headerConfig(
                        HeaderConfig.headerConfig().overwriteHeadersWithName(HttpHeaders.AUTHORIZATION)))
                .header(HttpHeaders.AUTHORIZATION, anotherTouristAuthorization());
    }

    /** The value of the {@code Authorization} header for this user's requests, with this role (e.g. TOURIST). */
    public String authorizationOf(User user, String role) {
        return "Bearer " + issueToken(user, role).getTokenValue();
    }

    private User saveTourist() {
        User user = users.save(TestData.user());
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        tourists.save(tourist);
        touristUserIds.add(user.getId());
        return user;
    }

    /** Every following request carries an access token for this user, with this role, as Keycloak would issue. */
    private void sendTokenOf(User user, String role) {
        loggedInExternalId = user.getExternalId();
        Jwt token = issueToken(user, role);
        RestAssured.requestSpecification = new RequestSpecBuilder()
                .addHeader("Authorization", "Bearer " + token.getTokenValue()).build();
    }

    private Jwt issueToken(User user, String role) {
        Jwt token = KeycloakTokens.accessToken(user.getExternalId(), user.getExternalId() + "@example.test",
                KeycloakTokens.ADULT_BIRTH_DATE, role);
        issuedTokens.add(token);
        return token;
    }
}
