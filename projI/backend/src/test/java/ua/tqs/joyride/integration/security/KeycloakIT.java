package ua.tqs.joyride.integration.security;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;

import com.jayway.jsonpath.JsonPath;

import io.restassured.http.ContentType;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.support.KeycloakTestServer;

/**
 * The real Keycloak, started with the realm the platform uses ({@code projI/keycloak/joyride-realm.json}):
 * its rules (default role, unique emails, birth date on sign-up) and its real, signed tokens on the API.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class KeycloakIT {

    private static final String REALM = KeycloakTestServer.REALM;
    private static final String ADMIN_USER = KeycloakTestServer.ADMIN_USER;
    /** Generated for each run; the container is thrown away afterwards. */
    private static final String ADMIN_PASSWORD = KeycloakTestServer.ADMIN_PASSWORD;
    /**
     * Test-only client created in the container, so the test can log in without a browser.
     * Like joyride-frontend, its tokens are issued for the API (audience joyride-backend).
     */
    private static final String TEST_CLIENT = "joyride-it";
    /** Test-only client whose tokens are not issued for the API (no joyride-backend audience). */
    private static final String OTHER_CLIENT = "joyride-it-other";

    /** Shared with the other tests that need Keycloak; configured as in Docker Compose (create-users.sh). */
    static final GenericContainer<?> KEYCLOAK = KeycloakTestServer.container();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private OperatorRepository operators;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    @Autowired
    private TransactionTemplate transaction;

    /** Company created by a test, removed afterwards with its vehicles and the link of its operator. */
    private Company company;
    private UUID operatorUserId;
    /** Token of the admin of the SCRUM-48 tests, created the first time a test needs one. */
    private String adminAccessToken;

    @DynamicPropertySource
    static void keycloakProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> realmUrl());
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
            () -> realmUrl() + "/protocol/openid-connect/certs");
        // Admin features (SCRUM-48): the backend's service account, configured by create-users.sh
        registry.add("joyride.keycloak.admin.base-url", KeycloakTestServer::baseUrl);
        registry.add("joyride.keycloak.admin.client-secret", () -> KeycloakTestServer.BACKEND_CLIENT_SECRET);
    }

    @BeforeAll
    static void createTestClients() {
        createClient(TEST_CLIENT, List.of(Map.of(
            "name", "joyride-backend audience",
            "protocol", "openid-connect",
            "protocolMapper", "oidc-audience-mapper",
            "config", Map.of("included.client.audience", "joyride-backend", "access.token.claim", "true"))));
        createClient(OTHER_CLIENT, List.of());
    }

    private static void createClient(String clientId, List<Map<String, Object>> protocolMappers) {
        given().auth().oauth2(adminToken()).contentType(ContentType.JSON)
            .body(Map.of(
                "clientId", clientId,
                "publicClient", true,
                "standardFlowEnabled", false,
                "directAccessGrantsEnabled", true,
                "protocolMappers", protocolMappers))
            .post(adminUrl() + "/clients")
            .then().statusCode(201);
    }

    @Test
    void everyNewAccountIsATouristAndItsRealTokenOpensTheJoyRideAccount() throws Exception {
        String email = "it.tourist." + UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        createUser(email, password, "1990-03-01");

        mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + login(email, password)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value(email))
            .andExpect(jsonPath("$.firstName").value("Test"))
            .andExpect(jsonPath("$.roles", contains("TOURIST")));
    }

    /** BR1, with a real token: the birth date asked by Keycloak decides. */
    @Test
    void minorGetsNoJoyRideAccount() throws Exception {
        String email = "it.minor." + UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        createUser(email, password, LocalDate.now(ClockConfig.PLATFORM_ZONE).minusYears(16).toString());

        mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + login(email, password)))
            .andExpect(status().isUnprocessableContent());
    }

    /** BR2: a@x.com already exists, so A@x.com is refused. */
    @Test
    void emailIsUniqueIgnoringCase() {
        String suffix = UUID.randomUUID().toString();
        int first = createUser("br2." + suffix + "@example.test", UUID.randomUUID().toString(), "1990-03-01");
        int second = createUser("BR2." + suffix + "@Example.test", UUID.randomUUID().toString(), "1990-03-01");

        assertThat(first).isEqualTo(201);
        assertThat(second).isEqualTo(409);
    }

    @Test
    void signUpAsksForTheBirthDate() {
        Map<String, Object> birthdate = given().auth().oauth2(adminToken())
            .get(adminUrl() + "/users/profile")
            .then().statusCode(200)
            .extract().jsonPath().getMap("attributes.find { it.name == 'birthdate' }");

        assertThat(birthdate).isNotNull();
        assertThat(birthdate).extractingByKey("required").asString().contains("user");
        assertThat(birthdate).extractingByKey("validations").asString().contains("iso-date");
    }

    /**
     * An operator is created by the admin, with only the OPERATOR role and no birth date (only tourists need one):
     * Keycloak must not ask them to complete their profile, and the account opens as an operator.
     */
    @Test
    void operatorAddedByTheAdminLogsInWithoutABirthDate() throws Exception {
        String email = "it.operator." + UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        assertThat(createUser(email, password, null)).isEqualTo(201);
        String userId = userId(email);
        setRealmRoles(userId, "OPERATOR", "default-roles-joyride");

        mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + login(email, password)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roles", contains("OPERATOR")));
    }

    /** The API accepts only tokens issued for it: a valid token of another client of the realm is refused. */
    @Test
    void tokenIssuedForAnotherClientIsRefused() throws Exception {
        String email = "it.other." + UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        createUser(email, password, "1990-03-01");

        mvc.perform(get("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + login(OTHER_CLIENT, email, password)))
            .andExpect(status().isUnauthorized());
    }

    /**
     * create-users.sh (keycloak-init) creates the accounts of projI/.env: the demonstration tourist keeps the default
     * roles (TOURIST) and gets a birth date, an adult's (BR1); the platform admin and the demonstration operator get
     * only their own role. Each opens its JoyRide account with a real token.
     */
    @Test
    void initScriptCreatesTheTouristWithABirthDateAndTheAdminAndOperatorWithOnlyTheirRole() throws Exception {
        assertThat(attribute(KeycloakTestServer.DEMO_TOURIST_EMAIL, "birthdate")).containsExactly("1990-01-01");
        assertThat(attribute(KeycloakTestServer.PLATFORM_ADMIN_EMAIL, "birthdate")).isNull();

        assertRolesAfterLogin(KeycloakTestServer.DEMO_TOURIST_EMAIL, KeycloakTestServer.DEMO_TOURIST_PASSWORD,
            "TOURIST");
        assertRolesAfterLogin(KeycloakTestServer.PLATFORM_ADMIN_EMAIL, KeycloakTestServer.PLATFORM_ADMIN_PASSWORD,
            "ADMIN");
        assertRolesAfterLogin(KeycloakTestServer.DEMO_OPERATOR_EMAIL, KeycloakTestServer.DEMO_OPERATOR_PASSWORD,
            "OPERATOR");
    }

    /**
     * On a deployed platform (JOYRIDE_PUBLIC_URL other than http://localhost), create-users.sh points the web UI's
     * client to that address only, so Keycloak sends users back nowhere else.
     */
    @Test
    void initScriptPointsTheFrontendClientToThePublicAddressOnly() {
        String url = KeycloakTestServer.PUBLIC_URL;
        Map<String, Object> client = given().auth().oauth2(adminToken())
            .queryParam("clientId", "joyride-frontend")
            .get(adminUrl() + "/clients")
            .then().statusCode(200)
            .extract().jsonPath().getMap("[0]");

        assertThat(client).containsEntry("rootUrl", url)
            .containsEntry("redirectUris", List.of(url + "/*"))
            .containsEntry("webOrigins", List.of(url));
        assertThat(client).extractingByKey("attributes").asInstanceOf(InstanceOfAssertFactories.MAP)
            .containsEntry("post.logout.redirect.uris", url + "/*");
    }

    private void assertRolesAfterLogin(String email, String password, String role) throws Exception {
        mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + login(email, password)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roles", contains(role)));
    }

    /** A user's attribute in Keycloak (null when the user has none). */
    private static List<String> attribute(String email, String name) {
        return given().auth().oauth2(adminToken())
            .queryParam("email", email).queryParam("exact", true)
            .get(adminUrl() + "/users")
            .then().statusCode(200)
            .extract().path("[0].attributes." + name);
    }

    @Test
    void tokenWithoutValidSignatureIsRefused() throws Exception {
        String email = "it.forged." + UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        createUser(email, password, "1990-03-01");
        String[] parts = login(email, password).split("\\.");
        String otherSignature = new StringBuilder(parts[2]).reverse().toString();

        mvc.perform(get("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + parts[0] + "." + parts[1] + "." + otherSignature))
            .andExpect(status().isUnauthorized());
    }

    @AfterEach
    void removeFleet() {
        if (company == null) {
            return;
        }
        vehicles.deleteAll(vehicles.findByCompanyIdOrderByCodeAsc(company.getId()));
        if (operatorUserId != null) {
            Operator operator = operators.findById(operatorUserId).orElseThrow();
            operator.setCompany(null);
            operators.save(operator);
            operatorUserId = null;
        }
        companies.deleteById(company.getId());
        company = null;
    }

    /** SCRUM-51 with a real token: an operator added by the admin changes the state of their company's vehicle. */
    @Test
    void operatorWithARealTokenChangesTheStateOfTheirCompanysVehicle() throws Exception {
        String email = "it.fleet." + UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        assertThat(createUser(email, password, null)).isEqualTo(201);
        String keycloakId = userId(email);
        setRealmRoles(keycloakId, "OPERATOR", "default-roles-joyride");
        String token = login(email, password);
        openJoyRideAccount(token);
        assignToNewCompany(keycloakId);
        UUID vehicleId = saveVehicle(VehicleState.AVAILABLE);

        mvc.perform(changeState(vehicleId, VehicleState.INACTIVE, token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(vehicleId.toString()))
            .andExpect(jsonPath("$.state").value("INACTIVE"));

        assertThat(stateOf(vehicleId)).isEqualTo(VehicleState.INACTIVE);
    }

    /** SCRUM-51 with a real token: a tourist has no fleet, so they can't change a vehicle's state. */
    @Test
    void touristWithARealTokenCannotChangeAVehiclesState() throws Exception {
        String email = "it.notoperator." + UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        createUser(email, password, "1990-03-01");
        String token = login(email, password);
        openJoyRideAccount(token);
        company = companies.save(TestData.company());
        UUID vehicleId = saveVehicle(VehicleState.AVAILABLE);

        mvc.perform(changeState(vehicleId, VehicleState.INACTIVE, token))
            .andExpect(status().isForbidden());

        assertThat(stateOf(vehicleId)).isEqualTo(VehicleState.AVAILABLE);
    }

    /**
     * SCRUM-48 with the real Keycloak: the admin registers a company with its first operator; the operator must
     * change the temporary password, then logs in and manages their company's hubs.
     */
    @Test
    void operatorRegisteredByTheAdminChangesTheTemporaryPasswordAndManagesTheirCompany() throws Exception {
        String operatorEmail = "it.registered." + UUID.randomUUID() + "@example.test";
        String temporaryPassword = UUID.randomUUID().toString();

        String companyId = registerCompany(operatorEmail, temporaryPassword);

        // Keycloak accepts the temporary password but asks for a new one first (required action UPDATE_PASSWORD)
        assertThat(loginError(operatorEmail, temporaryPassword)).isEqualTo("Account is not fully set up");
        String password = changePassword(operatorEmail);
        String token = login(operatorEmail, password);
        mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roles", contains("OPERATOR")));
        mvc.perform(get("/api/v1/hubs").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isOk());
        assertThat(operators.findById(operatorUserId).orElseThrow().getCompany().getId().toString())
            .isEqualTo(companyId);
    }

    /** SCRUM-48: the operators of a deactivated company cannot log in; they can again once it is reactivated. */
    @Test
    void operatorsOfADeactivatedCompanyCannotLogIn() throws Exception {
        String operatorEmail = "it.deactivated." + UUID.randomUUID() + "@example.test";
        String companyId = registerCompany(operatorEmail, UUID.randomUUID().toString());
        String password = changePassword(operatorEmail);

        mvc.perform(asAdmin(put("/api/v1/companies/" + companyId + "/status"), "{\"active\": false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.active").value(false));
        assertThat(loginError(operatorEmail, password)).isEqualTo("Account disabled");

        mvc.perform(asAdmin(put("/api/v1/companies/" + companyId + "/status"), "{\"active\": true}"))
            .andExpect(status().isOk());
        assertThat(login(operatorEmail, password)).isNotBlank();
    }

    /** SCRUM-48: the admin makes a tourist an admin, then deactivates the account, which can no longer log in. */
    @Test
    void adminChangesTheRoleOfAnAccountAndDeactivatesIt() throws Exception {
        String email = "it.promoted." + UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        createUser(email, password, "1990-03-01");
        String accountId = userId(email);

        mvc.perform(asAdmin(put("/api/v1/accounts/" + accountId + "/roles"), "{\"roles\": [\"ADMIN\"]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roles", contains("ADMIN")));
        mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + login(email, password)))
            .andExpect(jsonPath("$.roles", contains("ADMIN")));

        mvc.perform(asAdmin(put("/api/v1/accounts/" + accountId + "/status"), "{\"enabled\": false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.enabled").value(false));
        assertThat(loginError(email, password)).isEqualTo("Account disabled");
    }

    /** SCRUM-48: an operator registered with an email that is already taken: nothing is created. */
    @Test
    void companyWithATakenOperatorEmailIsNotCreated() throws Exception {
        String takenEmail = "it.taken." + UUID.randomUUID() + "@example.test";
        createUser(takenEmail, UUID.randomUUID().toString(), "1990-03-01");
        String name = "IT Company " + UUID.randomUUID();
        long before = companies.count();

        mvc.perform(asAdmin(post("/api/v1/companies"), companyJson(name, takenEmail, UUID.randomUUID().toString())))
            .andExpect(status().isConflict());

        assertThat(companies.count()).isEqualTo(before);
    }

    /** POST /api/v1/companies as the admin; remembers the company and its operator for the clean-up. */
    private String registerCompany(String operatorEmail, String temporaryPassword) throws Exception {
        String name = "IT Company " + UUID.randomUUID();
        String body = mvc.perform(asAdmin(post("/api/v1/companies"), companyJson(name, operatorEmail, temporaryPassword)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value(name))
            .andReturn().getResponse().getContentAsString();
        String companyId = JsonPath.read(body, "$.id");
        company = companies.findById(UUID.fromString(companyId)).orElseThrow();
        operatorUserId = users.findByExternalId(userId(operatorEmail)).orElseThrow().getId();
        return companyId;
    }

    private static String companyJson(String name, String operatorEmail, String temporaryPassword) {
        return """
            {"name": "%s", "email": "company@example.test", "nif": "%s",
            "operator": {"email": "%s", "firstName": "Test", "lastName": "Operator", "temporaryPassword": "%s"}}
            """.formatted(name, TestData.randomNif(), operatorEmail, temporaryPassword);
    }

    /** The operator chooses a new password on Keycloak's page; here, through the admin API. */
    private static String changePassword(String email) {
        String password = UUID.randomUUID().toString();
        given().auth().oauth2(adminToken()).contentType(ContentType.JSON)
            .body(Map.of("type", "password", "value", password, "temporary", false))
            .put(adminUrl() + "/users/" + userId(email) + "/reset-password")
            .then().statusCode(204);
        return password;
    }

    /** A request with the token of a new JoyRide admin (role ADMIN only, as create-users.sh makes them). */
    private MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request, String json) {
        if (adminAccessToken == null) {
            String email = "it.admin." + UUID.randomUUID() + "@example.test";
            String password = UUID.randomUUID().toString();
            createUser(email, password, null);
            setRealmRoles(userId(email), "ADMIN", "default-roles-joyride");
            adminAccessToken = login(email, password);
        }
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminAccessToken)
            .contentType(MediaType.APPLICATION_JSON)
            .content(json);
    }

    /** Keycloak's reason for refusing a login (error_description), e.g. "Account disabled". */
    private static String loginError(String email, String password) {
        return given().contentType(ContentType.URLENC)
            .formParam("grant_type", "password")
            .formParam("client_id", TEST_CLIENT)
            .formParam("scope", "openid")
            .formParam("username", email)
            .formParam("password", password)
            .post(realmUrl() + "/protocol/openid-connect/token")
            .then().statusCode(400)
            .extract().path("error_description");
    }

    /** The web UI calls GET /users/me right after login, which creates the JoyRide account and its profiles. */
    private void openJoyRideAccount(String token) throws Exception {
        mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isOk());
    }

    /** Links the operator to a new company in the database; the app has no way to do it yet. */
    private void assignToNewCompany(String keycloakId) {
        company = companies.save(TestData.company());
        operatorUserId = users.findByExternalId(keycloakId).orElseThrow().getId();
        Operator operator = operators.findById(operatorUserId).orElseThrow();
        operator.setCompany(company);
        operators.save(operator);
    }

    private UUID saveVehicle(VehicleState state) {
        Vehicle vehicle = TestData.vehicle(company, null);
        vehicle.setStatus(vehicleStatuses.findByStatus(state).orElseThrow());
        return vehicles.save(vehicle).getId();
    }

    private VehicleState stateOf(UUID vehicleId) {
        return transaction.execute(tx -> vehicles.findById(vehicleId).orElseThrow().getStatus().getStatus());
    }

    private static MockHttpServletRequestBuilder changeState(
            UUID vehicleId, VehicleState state, String token) {
        return put("/api/v1/vehicles/" + vehicleId + "/state")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"state\": \"" + state.name() + "\"}");
    }

    /** Creates an account through Keycloak's admin API and returns the HTTP status; birthDate may be null. */
    private static int createUser(String email, String password, String birthDate) {
        Map<String, Object> user = new HashMap<>(Map.of(
            "username", email,
            "email", email,
            "firstName", "Test",
            "lastName", "Tourist",
            "enabled", true,
            "emailVerified", true,
            "credentials", List.of(Map.of("type", "password", "value", password, "temporary", false))));
        if (birthDate != null) {
            user.put("attributes", Map.of("birthdate", List.of(birthDate)));
        }
        return given().auth().oauth2(adminToken()).contentType(ContentType.JSON)
            .body(user)
            .post(adminUrl() + "/users")
            .then().extract().statusCode();
    }

    private static String userId(String email) {
        return given().auth().oauth2(adminToken())
            .queryParam("email", email).queryParam("exact", true)
            .get(adminUrl() + "/users")
            .then().statusCode(200)
            .extract().path("[0].id");
    }

    /** Gives the user the realm role {@code add} and takes away {@code remove}, as the admin does. */
    private static void setRealmRoles(String userId, String add, String remove) {
        String mappings = adminUrl() + "/users/" + userId + "/role-mappings/realm";
        given().auth().oauth2(adminToken()).contentType(ContentType.JSON).body(List.of(role(add)))
            .post(mappings).then().statusCode(204);
        given().auth().oauth2(adminToken()).contentType(ContentType.JSON).body(List.of(role(remove)))
            .delete(mappings).then().statusCode(204);
    }

    private static Map<String, Object> role(String name) {
        return given().auth().oauth2(adminToken())
            .get(adminUrl() + "/roles/" + name)
            .then().statusCode(200)
            .extract().jsonPath().getMap("");
    }

    private static String login(String email, String password) {
        return login(TEST_CLIENT, email, password);
    }

    private static String login(String clientId, String email, String password) {
        return given().contentType(ContentType.URLENC)
            .formParam("grant_type", "password")
            .formParam("client_id", clientId)
            .formParam("scope", "openid")
            .formParam("username", email)
            .formParam("password", password)
            .post(realmUrl() + "/protocol/openid-connect/token")
            .then().statusCode(200)
            .extract().path("access_token");
    }

    private static String adminToken() {
        return given().contentType(ContentType.URLENC)
            .formParam("grant_type", "password")
            .formParam("client_id", "admin-cli")
            .formParam("username", ADMIN_USER)
            .formParam("password", ADMIN_PASSWORD)
            .post(baseUrl() + "/realms/master/protocol/openid-connect/token")
            .then().statusCode(200)
            .extract().path("access_token");
    }

    private static String baseUrl() {
        return "http://" + KEYCLOAK.getHost() + ":" + KEYCLOAK.getMappedPort(8080);
    }

    private static String realmUrl() {
        return baseUrl() + "/realms/" + REALM;
    }

    private static String adminUrl() {
        return baseUrl() + "/admin/realms/" + REALM;
    }
}
