package ua.tqs.joyride.bdd;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import ua.tqs.joyride.support.KeycloakTokens;

/** Steps of login_by_role.feature (SCRUM-47). A new instance is created for each scenario. */
public class LoginByRoleSteps {

    private final MockMvc mvc;
    private final CucumberSpringConfiguration.IssuedTokens issuedTokens;
    /** The same fixed clock the application uses, so "today" here is "today" for the age check (BR1). */
    private final Clock clock;

    private String accessToken;
    private ResultActions response;

    public LoginByRoleSteps(MockMvc mvc, CucumberSpringConfiguration.IssuedTokens issuedTokens, Clock clock) {
        this.mvc = mvc;
        this.issuedTokens = issuedTokens;
        this.clock = clock;
    }

    @Given("a person signed up in Keycloak with the email {string}")
    public void signedUpWithEmail(String email) {
        // Keycloak gives the TOURIST role to everyone who signs up (default role of the realm)
        accessToken = issueToken(email, KeycloakTokens.ADULT_BIRTH_DATE, "TOURIST");
    }

    @Given("a person who turns 18 today signed up in Keycloak")
    public void turns18Today() {
        accessToken = issueToken(UUID.randomUUID() + "@example.test", today().minusYears(18), "TOURIST");
    }

    @Given("a person who turns 18 tomorrow signed up in Keycloak")
    public void turns18Tomorrow() {
        LocalDate oneDayShort = today().minusYears(18).plusDays(1);
        accessToken = issueToken(UUID.randomUUID() + "@example.test", oneDayShort, "TOURIST");
    }

    @Given("a user with the role {string} logged in through Keycloak")
    public void loggedInWithRole(String role) {
        accessToken = issueToken(UUID.randomUUID() + "@example.test", KeycloakTokens.ADULT_BIRTH_DATE, role);
    }

    @Given("a person who is not logged in")
    public void notLoggedIn() {
        accessToken = null;
    }

    @When("they open their JoyRide account")
    public void openAccount() throws Exception {
        response = mvc.perform(withToken(get("/api/v1/users/me")));
    }

    @When("they open an area reserved to admins")
    public void openAdminArea() throws Exception {
        response = mvc.perform(withToken(get("/api/v1/test-admin-area")));
    }

    @Then("the account has the email {string}")
    public void accountHasEmail(String email) throws Exception {
        response.andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
    }

    @Then("the account has the role {string}")
    public void accountHasRole(String role) throws Exception {
        response.andExpect(status().isOk()).andExpect(jsonPath("$.roles", contains(role)));
    }

    @Then("they are asked to log in")
    public void askedToLogIn() throws Exception {
        response.andExpect(status().isUnauthorized());
    }

    @Then("they are told that tourists must be at least 18 years old")
    public void toldMinimumAge() throws Exception {
        response.andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.detail").value("Tourists must be at least 18 years old to register."));
    }

    @Then("access is denied")
    public void accessDenied() throws Exception {
        response.andExpect(status().isForbidden());
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private String issueToken(String email, LocalDate birthDate, String role) {
        Jwt jwt = KeycloakTokens.accessToken(UUID.randomUUID().toString(), email, birthDate, role);
        issuedTokens.add(jwt);
        return jwt.getTokenValue();
    }

    private MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder request) {
        return accessToken == null ? request : request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }
}
