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
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.support.KeycloakTokens;
import ua.tqs.joyride.support.MutableClock;

/**
 * Steps shared by every feature: the time, companies, logging in (as an operator or a tourist) and refused requests.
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
    private final CompanyRepository companies;
    private final HubRepository hubs;
    private final VehicleRepository vehicles;
    private final MaintenanceTicketRepository tickets;
    private final TripRepository trips;
    private final BookingRepository bookings;

    private final Map<String, Company> companiesByName = new HashMap<>();
    private final List<UUID> operatorUserIds = new ArrayList<>();
    private final List<UUID> touristUserIds = new ArrayList<>();
    private Company loggedInCompany;
    private Response response;

    @SuppressWarnings("java:S107") // one repository per table to clean up after each scenario
    public CommonSteps(CucumberSpringConfiguration.IssuedTokens issuedTokens, MutableClock clock,
            UserRepository users, OperatorRepository operators, TouristRepository tourists,
            CompanyRepository companies, HubRepository hubs, VehicleRepository vehicles,
            MaintenanceTicketRepository tickets, TripRepository trips, BookingRepository bookings) {
        this.issuedTokens = issuedTokens;
        this.clock = clock;
        this.users = users;
        this.operators = operators;
        this.tourists = tourists;
        this.companies = companies;
        this.hubs = hubs;
        this.vehicles = vehicles;
        this.tickets = tickets;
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
        tickets.deleteAllInBatch();
        vehicles.deleteAllInBatch();
        hubs.deleteAllInBatch();
        operators.deleteAllById(operatorUserIds);
        tourists.deleteAllById(touristUserIds);
        users.deleteAllById(operatorUserIds);
        users.deleteAllById(touristUserIds);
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

    public Company loggedInCompany() {
        return loggedInCompany;
    }

    public Response response() {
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
