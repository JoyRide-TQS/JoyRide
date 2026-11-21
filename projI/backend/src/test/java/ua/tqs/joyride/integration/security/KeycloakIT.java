package ua.tqs.joyride.integration.security;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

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

/**
 * The real Keycloak, started with the realm the platform uses ({@code projI/keycloak/joyride-realm.json}):
 * its rules (default role, unique emails, birth date on sign-up) and its real, signed tokens on the API.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class KeycloakIT {

    private static final String REALM = "joyride";
    private static final String ADMIN_USER = "admin";
    /** Generated for each run; the container is thrown away afterwards. */
    private static final String ADMIN_PASSWORD = UUID.randomUUID().toString();
    /**
     * Test-only client created in the container, so the test can log in without a browser.
     * Like joyride-frontend, its tokens are issued for the API (audience joyride-backend).
     */
    private static final String TEST_CLIENT = "joyride-it";
    /** Test-only client whose tokens are not issued for the API (no joyride-backend audience). */
    private static final String OTHER_CLIENT = "joyride-it-other";

    static final GenericContainer<?> KEYCLOAK = new GenericContainer<>("quay.io/keycloak/keycloak:26.4.0")
        .withCommand("start-dev", "--import-realm")
        .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", ADMIN_USER)
        .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", ADMIN_PASSWORD)
        .withCopyFileToContainer(MountableFile.forHostPath("../keycloak/joyride-realm.json"),
            "/opt/keycloak/data/import/joyride-realm.json")
        .withExposedPorts(8080)
        .waitingFor(Wait.forHttp("/realms/" + REALM).forPort(8080).withStartupTimeout(Duration.ofMinutes(3)));

    static {
        KEYCLOAK.start();
    }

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

    @DynamicPropertySource
    static void keycloakProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> realmUrl());
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
            () -> realmUrl() + "/protocol/openid-connect/certs");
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
