package ua.tqs.joyride.bdd.admin;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.RestAssured;
import io.restassured.config.HeaderConfig;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ua.tqs.joyride.bdd.CommonSteps;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.identity.DirectoryAccount;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.support.InMemoryAccountDirectory;
import ua.tqs.joyride.support.MutableClock;

/**
 * Steps of manage_companies_accounts.feature (SCRUM-48). They drive the admin REST API, like the web UI does; Keycloak's
 * accounts are kept by {@link InMemoryAccountDirectory}. Logging in is in {@link CommonSteps}.
 */
public class AdminSteps {

    private static final String COMPANIES = "/api/v1/companies";
    private static final String ACCOUNTS = "/api/v1/accounts";

    private final CommonSteps common;
    private final InMemoryAccountDirectory directory;
    private final CompanyRepository companies;
    private final OperatorRepository operators;
    private final UserRepository users;
    private final HubRepository hubs;
    private final MutableClock clock;

    /** The company the scenario last mentioned: the company of an account given the OPERATOR role. */
    private Company lastCompany;
    private long companiesBefore;
    private int accountsBefore;
    private Response hubList;

    public AdminSteps(CommonSteps common, InMemoryAccountDirectory directory, CompanyRepository companies,
            OperatorRepository operators, UserRepository users, HubRepository hubs, MutableClock clock) {
        this.common = common;
        this.directory = directory;
        this.companies = companies;
        this.operators = operators;
        this.users = users;
        this.hubs = hubs;
        this.clock = clock;
    }

    @Before
    public void forgetAccounts() {
        directory.reset();
    }

    @Given("the company {string} exists")
    public void theCompanyExists(String name) {
        lastCompany = common.company(name);
    }

    @Given("an account {string} exists in Keycloak with the role {string}")
    public void anAccountExists(String email, String role) {
        directory.addAccount(email, Set.of(Role.valueOf(role)), LocalDate.of(1990, 3, 1));
    }

    @Given("an account {string} born {int} years ago exists in Keycloak with the role {string}")
    public void anAccountBornYearsAgoExists(String email, int years, String role) {
        directory.addAccount(email, Set.of(Role.valueOf(role)), LocalDate.now(clock).minusYears(years));
    }

    @Given("I registered the company {string} with its operator {string}")
    public void iRegisteredTheCompany(String name, String operatorEmail) {
        iRegisterTheCompany(name, TestData.randomNif(), operatorEmail);
        assertThat(common.response().statusCode()).isEqualTo(201);
    }

    @When("I register the company {string} with the NIF {string} and its operator {string}")
    public void iRegisterTheCompany(String name, String nif, String operatorEmail) {
        register(registration(name, nif, operatorEmail));
    }

    @When("I register a company whose {word} is {string}")
    public void iRegisterACompanyWhose(String field, String value) {
        registerWith(field, value);
    }

    @When("I register a company whose operator {word} is {string}")
    public void iRegisterACompanyWhoseOperator(String field, String value) {
        registerWith("operator " + field, value);
    }

    private void registerWith(String field, String value) {
        Map<String, Object> body = registration("Ria Tours", "500000009", "operator@ria.example.test");
        @SuppressWarnings("unchecked")
        Map<String, Object> operator = (Map<String, Object>) body.get("operator");
        switch (field) {
            case "name" -> body.put("name", value);
            case "email" -> body.put("email", value);
            case "NIF" -> body.put("nif", value);
            case "operator email" -> operator.put("email", value);
            case "password" -> operator.put("temporaryPassword", value);
            default -> throw new IllegalArgumentException("Unknown field " + field);
        }
        register(body);
    }

    @When("I change the company {string} to {string} with the email {string}")
    public void iChangeTheCompany(String name, String newName, String email) {
        Company company = companyNamed(name);
        common.setResponse(given().contentType(ContentType.JSON)
            .body(Map.of("name", newName, "email", email, "nif", company.getNif()))
            .put(COMPANIES + "/" + company.getId()));
        assertThat(common.response().statusCode()).isEqualTo(200);
    }

    @When("I deactivate the company {string}")
    public void iDeactivateTheCompany(String name) {
        common.setResponse(given().contentType(ContentType.JSON).body(Map.of("active", false))
            .put(COMPANIES + "/" + companyNamed(name).getId() + "/status"));
        assertThat(common.response().statusCode()).isEqualTo(200);
    }

    @When("{string} logs in and registers the hub {string}")
    public void operatorRegistersAHub(String email, String hubName) {
        String authorization = logIn(email);
        Map<String, Object> hub = Map.of("name", hubName, "address", "1 Synthetic Street", "latitude", 40.6406,
            "longitude", -8.6538, "maxVehicles", 10, "openingHours", "09:00", "closingHours", "19:00");
        common.setResponse(as(authorization).contentType(ContentType.JSON).body(hub)
            .post("/api/v1/hubs"));
        assertThat(common.response().statusCode()).isEqualTo(201);
    }

    @When("{string} logs in and lists the hubs")
    public void operatorListsTheHubs(String email) {
        hubList = as(logIn(email)).get("/api/v1/hubs");
        assertThat(hubList.statusCode()).isEqualTo(200);
    }

    @When("I list the accounts")
    public void iListTheAccounts() {
        common.setResponse(given().queryParam("size", 100).get(ACCOUNTS));
        assertThat(common.response().statusCode()).isEqualTo(200);
    }

    @When("I change the email of {string} to {string}")
    public void iChangeTheEmail(String email, String newEmail) {
        common.setResponse(given().contentType(ContentType.JSON)
            .body(Map.of("email", newEmail, "firstName", "Test", "lastName", "User"))
            .put(ACCOUNTS + "/" + account(email).id()));
        assertThat(common.response().statusCode()).isEqualTo(200);
    }

    @When("I give {string} the roles {string}")
    public void iGiveTheRoles(String email, String roles) {
        setRoles(email, roles, lastCompany == null ? null : lastCompany.getId());
    }

    @When("I give {string} the roles {string} without a company")
    public void iGiveTheRolesWithoutACompany(String email, String roles) {
        setRoles(email, roles, null);
    }

    @When("I deactivate the account {string}")
    public void iDeactivateTheAccount(String email) {
        setEnabled(account(email).id(), false);
    }

    @When("I deactivate my own account")
    public void iDeactivateMyOwnAccount() {
        String me = common.loggedInExternalId();
        directory.addAccount(me, me + "@example.test", Set.of(Role.ADMIN), null);
        setEnabled(me, false);
    }

    @Then("the company {string} is created and active")
    public void theCompanyIsCreatedAndActive(String name) {
        assertThat(common.response().statusCode()).isEqualTo(201);
        assertThat(common.response().<String>path("name")).isEqualTo(name);
        assertThat(companyNamed(name).isActive()).isTrue();
    }

    @Then("the company {string} is inactive")
    public void theCompanyIsInactive(String name) {
        assertThat(companyNamed(name).isActive()).isFalse();
    }

    @Then("the company {string} does not exist")
    public void theCompanyDoesNotExist(String name) {
        assertThat(companies.findAll()).noneMatch(company -> company.getName().equalsIgnoreCase(name));
    }

    @Then("the account {string} is created in Keycloak with the role {string}")
    public void theAccountIsCreatedWithTheRole(String email, String role) {
        assertThat(account(email).roles()).containsExactly(Role.valueOf(role));
    }

    @Then("the account {string} exists in Keycloak")
    public void theAccountExists(String email) {
        assertThat(directory.findByEmail(email)).isPresent();
    }

    @Then("{string} must change the temporary password at the first login")
    public void mustChangeThePassword(String email) {
        assertThat(directory.mustChangePassword(email)).isTrue();
    }

    @Then("{string} is an operator of {string}")
    public void isAnOperatorOf(String email, String companyName) {
        String id = account(email).id();
        UUID userId = users.findByExternalId(id).orElseThrow().getId();
        assertThat(operators.findById(userId).orElseThrow().getCompany().getId())
            .isEqualTo(companyNamed(companyName).getId());
    }

    @Then("the hub {string} belongs to {string}")
    public void theHubBelongsTo(String hubName, String companyName) {
        UUID companyId = companyNamed(companyName).getId();
        assertThat(hubs.findByCompanyIdOrderByNameAsc(companyId)).extracting(Hub::getName).contains(hubName);
    }

    @Then("the hub {string} is not in the list")
    public void theHubIsNotInTheList(String hubName) {
        assertThat(hubList.jsonPath().getList("name", String.class)).doesNotContain(hubName);
    }

    @Then("no company and no account were created")
    public void noCompanyAndNoAccountWereCreated() {
        assertThat(companies.count()).isEqualTo(companiesBefore);
        noAccountWasCreated();
    }

    @Then("no account was created in Keycloak")
    public void noAccountWasCreated() {
        assertThat(directory.all()).hasSize(accountsBefore);
    }

    @Then("the companies list shows {string} with the email {string}")
    public void theCompaniesListShows(String name, String email) {
        Response list = given().get(COMPANIES);
        assertThat(list.statusCode()).isEqualTo(200);
        assertThat(list.jsonPath().getString("find { it.name == '" + name + "' }.email")).isEqualTo(email);
    }

    @Then("the accounts list shows {string} with the roles {string}")
    public void theAccountsListShows(String email, String roles) {
        assertThat(listed(email).get("roles")).isEqualTo(roleNames(roles));
        assertThat(listed(email).get("companyName")).isNull();
    }

    @Then("the accounts list shows {string} with the roles {string} in {string}")
    public void theAccountsListShowsInCompany(String email, String roles, String companyName) {
        assertThat(listed(email).get("roles")).isEqualTo(roleNames(roles));
        assertThat(listed(email).get("companyName")).isEqualTo(companyName);
    }

    @Then("{string} has the roles {string}")
    public void hasTheRoles(String email, String roles) {
        assertThat(account(email).roles()).isEqualTo(roles(roles));
    }

    @Then("{string} cannot log in")
    public void cannotLogIn(String email) {
        assertThat(directory.canLogIn(email)).isFalse();
    }

    @Then("{string} can log in")
    public void canLogIn(String email) {
        assertThat(directory.canLogIn(email)).isTrue();
    }

    private void register(Map<String, Object> body) {
        companiesBefore = companies.count();
        accountsBefore = directory.all().size();
        common.setResponse(given().contentType(ContentType.JSON).body(body).post(COMPANIES));
        cleanUpOperatorsAfterwards();
    }

    private void setRoles(String email, String roles, UUID companyId) {
        Map<String, Object> body = new HashMap<>();
        body.put("roles", roleNames(roles));
        body.put("companyId", companyId);
        common.setResponse(given().contentType(ContentType.JSON).body(body)
            .put(ACCOUNTS + "/" + account(email).id() + "/roles"));
        cleanUpOperatorsAfterwards();
    }

    private void setEnabled(String id, boolean enabled) {
        common.setResponse(given().contentType(ContentType.JSON).body(Map.of("enabled", enabled))
            .put(ACCOUNTS + "/" + id + "/status"));
    }

    /** The operator logs in through Keycloak and the web UI opens their JoyRide account; returns their header. */
    private String logIn(String email) {
        DirectoryAccount account = account(email);
        String authorization = common.authorizationOf(account.id(), account.email(), "OPERATOR");
        assertThat(as(authorization).get("/api/v1/users/me").statusCode())
            .isEqualTo(200);
        return authorization;
    }

    /** A request of another user than the logged-in admin: their Authorization header replaces the admin's. */
    private static RequestSpecification as(String authorization) {
        return given()
            .config(RestAssured.config().headerConfig(HeaderConfig.headerConfig().overwriteHeadersWithName("Authorization")))
            .header("Authorization", authorization);
    }

    /** The JoyRide users the admin API created for Keycloak accounts are deleted after the scenario. */
    private void cleanUpOperatorsAfterwards() {
        directory.all().forEach(account -> users.findByExternalId(account.id())
            .ifPresent(user -> common.deleteOperatorUserAfterwards(user.getId())));
    }

    private Map<String, Object> listed(String email) {
        List<Map<String, Object>> items = common.response().jsonPath().getList("items");
        return items.stream()
            .filter(item -> email.equals(item.get("email")))
            .findFirst()
            .orElseThrow(() -> new AssertionError(email + " is not in the list of accounts"));
    }

    private DirectoryAccount account(String email) {
        return directory.findByEmail(email).orElseThrow(() -> new AssertionError("No account " + email));
    }

    private Company companyNamed(String name) {
        return companies.findAll().stream()
            .filter(company -> company.getName().equals(name))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No company " + name));
    }

    private static Map<String, Object> registration(String name, String nif, String operatorEmail) {
        Map<String, Object> operator = new HashMap<>(Map.of("email", operatorEmail, "firstName", "Test",
            "lastName", "Operator", "temporaryPassword", "temporary-" + UUID.randomUUID()));
        return new HashMap<>(Map.of("name", name, "email", "contact@ria.example.test", "nif", nif,
            "operator", operator));
    }

    private static Set<Role> roles(String names) {
        return Arrays.stream(names.split(",")).map(String::strip).map(Role::valueOf)
            .collect(Collectors.toCollection(() -> EnumSet.noneOf(Role.class)));
    }

    /** Role names as the API lists them: sorted like the {@link Role} enum. */
    private static List<String> roleNames(String names) {
        return roles(names).stream().map(Role::name).toList();
    }
}
