package ua.tqs.joyride.integration.security;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import io.restassured.http.ContentType;
import io.restassured.response.Response;

import ua.tqs.joyride.exception.DuplicateResourceException;
import ua.tqs.joyride.exception.IdentityProviderException;
import ua.tqs.joyride.identity.AccountPage;
import ua.tqs.joyride.identity.DirectoryAccount;
import ua.tqs.joyride.identity.NewAccount;
import ua.tqs.joyride.identity.keycloak.KeycloakAccountDirectory;
import ua.tqs.joyride.identity.keycloak.KeycloakAdminProperties;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.support.KeycloakTestServer;

/**
 * The Keycloak adapter of the account port (SCRUM-48) against the real Keycloak, with the realm file and the
 * service account configured by create-users.sh, exactly as in Docker Compose. Synthetic accounts only.
 */
class KeycloakAccountDirectoryIT {

    /** Test-only client to try logging in without a browser. */
    private static final String LOGIN_CLIENT = "joyride-directory-it";

    private final KeycloakAccountDirectory directory = new KeycloakAccountDirectory(properties(
        KeycloakTestServer.BACKEND_CLIENT_SECRET));

    @BeforeAll
    static void createLoginClient() {
        int status = given().auth().oauth2(KeycloakTestServer.masterAdminToken()).contentType(ContentType.JSON)
            .body(Map.of("clientId", LOGIN_CLIENT, "publicClient", true, "standardFlowEnabled", false,
                "directAccessGrantsEnabled", true))
            .post(KeycloakTestServer.adminUrl() + "/clients")
            .then().extract().statusCode();
        assertThat(status).isIn(201, 409);
    }

    @Test
    void createsAnOperatorWhoMustChangeTheTemporaryPassword() {
        String email = newEmail("operator");
        String password = UUID.randomUUID().toString();

        String id = directory.createAccount(new NewAccount(email, "Test", "Operator", password, Set.of(Role.OPERATOR)));

        DirectoryAccount account = directory.findAccount(id).orElseThrow();
        assertThat(account.email()).isEqualTo(email);
        assertThat(account.firstName()).isEqualTo("Test");
        assertThat(account.enabled()).isTrue();
        // Only OPERATOR: the default roles (and with them TOURIST) are taken away
        assertThat(account.roles()).containsExactly(Role.OPERATOR);
        assertThat(loginError(email, password)).isEqualTo("Account is not fully set up");
    }

    /** BR2 in Keycloak: emails are unique ignoring case. */
    @Test
    void emailOfAnotherAccountIsRefusedIgnoringCase() {
        String email = newEmail("taken");
        directory.createAccount(new NewAccount(email, "Test", "One", UUID.randomUUID().toString(), Set.of(Role.ADMIN)));

        NewAccount sameEmail = new NewAccount(email.toUpperCase(), "Test", "Two", UUID.randomUUID().toString(),
            Set.of(Role.ADMIN));
        assertThatThrownBy(() -> directory.createAccount(sameEmail))
            .isInstanceOf(DuplicateResourceException.class)
            .hasMessageContaining("already exists");
    }

    @Test
    void setsExactlyTheRolesAsked() {
        String id = signUp(newEmail("roles"), UUID.randomUUID().toString(), "1990-03-01");
        assertThat(directory.findAccount(id).orElseThrow().roles()).containsExactly(Role.TOURIST);

        directory.setRoles(id, Set.of(Role.OPERATOR));
        assertThat(directory.findAccount(id).orElseThrow().roles()).containsExactly(Role.OPERATOR);

        directory.setRoles(id, Set.of(Role.TOURIST, Role.ADMIN));
        assertThat(directory.findAccount(id).orElseThrow().roles()).containsExactlyInAnyOrder(Role.TOURIST, Role.ADMIN);
    }

    @Test
    void disabledAccountCannotLogInUntilEnabledAgain() {
        String email = newEmail("disabled");
        String password = UUID.randomUUID().toString();
        String id = signUp(email, password, "1990-03-01");

        directory.setEnabled(id, false);
        assertThat(directory.findAccount(id).orElseThrow().enabled()).isFalse();
        assertThat(loginError(email, password)).isEqualTo("Account disabled");

        directory.setEnabled(id, true);
        assertThat(loginStatus(email, password)).isEqualTo(200);
    }

    /** The whole account is sent back, so data the admin does not edit (the birth date) is kept. */
    @Test
    void updatesTheProfileAndKeepsTheBirthDate() {
        String id = signUp(newEmail("profile"), UUID.randomUUID().toString(), "1990-03-01");
        String newEmail = newEmail("renamed");

        directory.updateProfile(id, newEmail, "New", "Name");

        DirectoryAccount account = directory.findAccount(id).orElseThrow();
        assertThat(account.email()).isEqualTo(newEmail);
        assertThat(account.firstName()).isEqualTo("New");
        assertThat(account.lastName()).isEqualTo("Name");
        assertThat(account.birthDate()).isEqualTo(LocalDate.of(1990, 3, 1));
    }

    @Test
    void emailTakenByAnotherAccountIsRefusedOnUpdate() {
        String taken = newEmail("first");
        signUp(taken, UUID.randomUUID().toString(), "1990-03-01");
        String id = signUp(newEmail("second"), UUID.randomUUID().toString(), "1990-03-01");

        assertThatThrownBy(() -> directory.updateProfile(id, taken, "Test", "User"))
            .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void listsAndCountsTheAccountsThatMatchTheSearch() {
        String marker = UUID.randomUUID().toString().substring(0, 8);
        signUp("list." + marker + ".a@example.test", UUID.randomUUID().toString(), "1990-03-01");
        signUp("list." + marker + ".b@example.test", UUID.randomUUID().toString(), "1990-03-01");

        AccountPage firstPage = directory.listAccounts(marker, 0, 1);
        AccountPage all = directory.listAccounts(marker, 0, 10);

        assertThat(firstPage.accounts()).hasSize(1);
        assertThat(firstPage.total()).isEqualTo(2);
        assertThat(all.accounts()).extracting(DirectoryAccount::email)
            .containsExactly("list." + marker + ".a@example.test", "list." + marker + ".b@example.test");
        assertThat(all.accounts()).allSatisfy(account -> assertThat(account.roles()).containsExactly(Role.TOURIST));
    }

    @Test
    void deletedOrUnknownAccountIsNotFound() {
        String id = directory.createAccount(
            new NewAccount(newEmail("deleted"), "Test", "User", UUID.randomUUID().toString(), Set.of(Role.ADMIN)));

        directory.deleteAccount(id);
        directory.deleteAccount(id);

        assertThat(directory.findAccount(id)).isEmpty();
        assertThat(directory.findAccount(UUID.randomUUID().toString())).isEmpty();
    }

    @Test
    void wrongClientSecretIsAnIdentityProviderError() {
        KeycloakAccountDirectory wrongSecret = new KeycloakAccountDirectory(properties("not-the-secret"));

        assertThatThrownBy(() -> wrongSecret.findAccount(UUID.randomUUID().toString()))
            .isInstanceOf(IdentityProviderException.class)
            .hasMessageNotContaining("not-the-secret");
    }

    @Test
    void missingClientSecretIsAnIdentityProviderError() {
        KeycloakAccountDirectory noSecret = new KeycloakAccountDirectory(properties(""));

        assertThatThrownBy(() -> noSecret.listAccounts(null, 0, 10))
            .isInstanceOf(IdentityProviderException.class)
            .hasMessageContaining("client-secret");
    }

    private static KeycloakAdminProperties properties(String secret) {
        return new KeycloakAdminProperties(KeycloakTestServer.baseUrl(), KeycloakTestServer.REALM, "joyride-backend",
            secret, null, null);
    }

    private static String newEmail(String prefix) {
        return "directory." + prefix + "." + UUID.randomUUID() + "@example.test";
    }

    /** A person who signed up on Keycloak's page (default roles, so TOURIST), with a password of their own. */
    private static String signUp(String email, String password, String birthDate) {
        Map<String, Object> user = new HashMap<>(Map.of(
            "username", email, "email", email, "firstName", "Test", "lastName", "Tourist",
            "enabled", true, "emailVerified", true,
            "attributes", Map.of("birthdate", List.of(birthDate)),
            "credentials", List.of(Map.of("type", "password", "value", password, "temporary", false))));
        String location = given().auth().oauth2(KeycloakTestServer.masterAdminToken()).contentType(ContentType.JSON)
            .body(user)
            .post(KeycloakTestServer.adminUrl() + "/users")
            .then().statusCode(201)
            .extract().header("Location");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    private static int loginStatus(String email, String password) {
        return login(email, password).statusCode();
    }

    private static String loginError(String email, String password) {
        return login(email, password).then().statusCode(400).extract().path("error_description");
    }

    private static Response login(String email, String password) {
        return given().contentType(ContentType.URLENC)
            .formParam("grant_type", "password")
            .formParam("client_id", LOGIN_CLIENT)
            .formParam("username", email)
            .formParam("password", password)
            .post(KeycloakTestServer.realmUrl() + "/protocol/openid-connect/token");
    }
}
