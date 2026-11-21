package ua.tqs.joyride.integration.security;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

import io.restassured.http.ContentType;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.config.ClockConfig;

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
    /** Test-only client created in the container, so the test can log in without a browser. */
    private static final String TEST_CLIENT = "joyride-it";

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

    @DynamicPropertySource
    static void keycloakProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> realmUrl());
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
            () -> realmUrl() + "/protocol/openid-connect/certs");
    }

    @BeforeAll
    static void createTestClient() {
        given().auth().oauth2(adminToken()).contentType(ContentType.JSON)
            .body(Map.of(
                "clientId", TEST_CLIENT,
                "publicClient", true,
                "standardFlowEnabled", false,
                "directAccessGrantsEnabled", true))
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

    /** Creates an account through Keycloak's admin API and returns the HTTP status. */
    private static int createUser(String email, String password, String birthDate) {
        return given().auth().oauth2(adminToken()).contentType(ContentType.JSON)
            .body(Map.of(
                "username", email,
                "email", email,
                "firstName", "Test",
                "lastName", "Tourist",
                "enabled", true,
                "emailVerified", true,
                "attributes", Map.of("birthdate", List.of(birthDate)),
                "credentials", List.of(Map.of("type", "password", "value", password, "temporary", false))))
            .post(adminUrl() + "/users")
            .then().extract().statusCode();
    }

    private static String login(String email, String password) {
        return given().contentType(ContentType.URLENC)
            .formParam("grant_type", "password")
            .formParam("client_id", TEST_CLIENT)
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
