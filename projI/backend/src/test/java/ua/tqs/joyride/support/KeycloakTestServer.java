package ua.tqs.joyride.support;

import static io.restassured.RestAssured.given;

import java.io.IOException;
import java.time.Duration;
import java.util.UUID;

import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

import io.restassured.http.ContentType;

/**
 * The real Keycloak for integration tests, started once per test run and shared by the test classes that need it:
 * the realm the platform uses ({@code projI/keycloak/joyride-realm.json}), configured by the same script as in Docker
 * Compose ({@code projI/keycloak/create-users.sh}), which gives the backend's service account its secret and roles.
 * Passwords and the secret are generated for each run; the container is thrown away afterwards.
 */
public final class KeycloakTestServer {

    public static final String REALM = "joyride";
    public static final String ADMIN_USER = "admin";
    public static final String ADMIN_PASSWORD = UUID.randomUUID().toString();
    /** Secret of the joyride-backend client, as JOYRIDE_BACKEND_CLIENT_SECRET in projI/.env. */
    public static final String BACKEND_CLIENT_SECRET = UUID.randomUUID().toString();

    private static final GenericContainer<?> CONTAINER =
        new GenericContainer<>("quay.io/keycloak/keycloak:26.4.0")
            .withCommand("start-dev", "--import-realm")
            .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", ADMIN_USER)
            .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", ADMIN_PASSWORD)
            .withCopyFileToContainer(MountableFile.forHostPath("../keycloak/joyride-realm.json"),
                "/opt/keycloak/data/import/joyride-realm.json")
            .withCopyFileToContainer(MountableFile.forHostPath("../keycloak/create-users.sh"),
                "/opt/keycloak/init/create-users.sh")
            .withExposedPorts(8080)
            .waitingFor(Wait.forHttp("/realms/" + REALM).forPort(8080).withStartupTimeout(Duration.ofMinutes(3)));

    static {
        CONTAINER.start();
        runInitScript();
    }

    private KeycloakTestServer() {
    }

    public static GenericContainer<?> container() {
        return CONTAINER;
    }

    public static String baseUrl() {
        return "http://" + CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(8080);
    }

    public static String realmUrl() {
        return baseUrl() + "/realms/" + REALM;
    }

    public static String adminUrl() {
        return baseUrl() + "/admin/realms/" + REALM;
    }

    /** A token of Keycloak's own administrator (master realm), to prepare test data through the admin API. */
    public static String masterAdminToken() {
        return given().contentType(ContentType.URLENC)
            .formParam("grant_type", "password")
            .formParam("client_id", "admin-cli")
            .formParam("username", ADMIN_USER)
            .formParam("password", ADMIN_PASSWORD)
            .post(baseUrl() + "/realms/master/protocol/openid-connect/token")
            .then().statusCode(200)
            .extract().path("access_token");
    }

    /** Runs create-users.sh inside the container, with the environment keycloak-init gets in Docker Compose. */
    private static void runInitScript() {
        try {
            ExecResult result = CONTAINER.execInContainer("env",
                "KEYCLOAK_URL=http://localhost:8080",
                "KEYCLOAK_ADMIN_USER=" + ADMIN_USER,
                "KEYCLOAK_ADMIN_PASSWORD=" + ADMIN_PASSWORD,
                "JOYRIDE_BACKEND_CLIENT_SECRET=" + BACKEND_CLIENT_SECRET,
                "bash", "/opt/keycloak/init/create-users.sh");
            if (result.getExitCode() != 0) {
                throw new IllegalStateException("create-users.sh failed: " + result.getStdout() + result.getStderr());
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not run create-users.sh", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while running create-users.sh", e);
        }
    }
}
