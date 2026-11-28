package ua.tqs.joyride.bdd.admin;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.response.Response;

import ua.tqs.joyride.bdd.CommonSteps;
import ua.tqs.joyride.bdd.CucumberSpringConfiguration;
import ua.tqs.joyride.entity.admin.Admin;
import ua.tqs.joyride.entity.Notification;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.admin.AdminRepository;
import ua.tqs.joyride.repository.NotificationRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.service.health.SystemComponent;
import ua.tqs.joyride.service.health.SystemHealthService;
import ua.tqs.joyride.support.MutableClock;
import ua.tqs.joyride.support.ScriptedProbes;

/**
 * Steps of system_health.feature (SCRUM-46). They read the system health through the REST API, as the web UI does;
 * {@link ScriptedProbes} plays the components. The scheduled monitor is off in the tests, so "the monitor checks" is
 * a call to {@link SystemHealthService#check()}. Logging in is in {@link CommonSteps}.
 */
public class SystemHealthSteps {

    private static final String SYSTEM_HEALTH = "/api/v1/system-health";
    private static final String OUTAGES = SYSTEM_HEALTH + "/outages";
    private static final Instant NOW = CucumberSpringConfiguration.NOW;

    private final CommonSteps common;
    private final ScriptedProbes probes;
    private final SystemHealthService health;
    private final MutableClock clock;
    private final UserRepository users;
    private final AdminRepository admins;
    private final NotificationRepository notifications;
    private final JdbcTemplate jdbc;

    private final List<UUID> otherAdminIds = new ArrayList<>();
    private Response page;

    @SuppressWarnings("java:S107") // the repositories the scenarios read and clean up
    public SystemHealthSteps(CommonSteps common, ScriptedProbes probes, SystemHealthService health,
            MutableClock clock, UserRepository users, AdminRepository admins, NotificationRepository notifications,
            JdbcTemplate jdbc) {
        this.common = common;
        this.probes = probes;
        this.health = health;
        this.clock = clock;
        this.users = users;
        this.admins = admins;
        this.notifications = notifications;
        this.jdbc = jdbc;
    }

    /** Every scenario starts with every component up, checked at {@link CucumberSpringConfiguration#NOW}. */
    @Before("@SCRUM-46")
    public void everyComponentAnswers() {
        probes.reset();
        health.check();
    }

    /** Before {@link CommonSteps} deletes the admins: their notifications, and the outages. */
    @After(value = "@SCRUM-46", order = 20000)
    public void deleteOutagesAndNotifications() {
        probes.reset();
        jdbc.update("delete from notification where type = 'SYSTEM_COMPONENT_DOWN'");
        jdbc.update("delete from component_outage");
    }

    /** After {@link CommonSteps} ran: the admins these scenarios created. */
    @After(value = "@SCRUM-46", order = 5000)
    public void deleteTheOtherAdmins() {
        admins.deleteAllById(otherAdminIds);
        users.deleteAllById(otherAdminIds);
        otherAdminIds.clear();
    }

    // ----- Given -----

    @Given("the database is not reachable")
    public void theDatabaseIsNotReachable() {
        probes.down(SystemComponent.DATABASE);
        health.check();
    }

    @Given("a component takes more than 2 seconds to answer")
    public void aComponentTakesMoreThanTwoSecondsToAnswer() {
        probes.slow(SystemComponent.KEYCLOAK, Duration.ofMillis(2_300));
    }

    @Given("I am on the System Health page")
    public void iAmOnTheSystemHealthPage() {
        iOpenTheSystemHealthPage();
        assertThat(page.<String>path("checkedAt")).isEqualTo(NOW.toString());
    }

    /** It stops answering between two checks: nobody has seen it yet. */
    @Given("the database stops answering")
    public void theDatabaseStopsAnswering() {
        probes.down(SystemComponent.DATABASE);
    }

    @Given("another admin exists")
    public void anotherAdminExists() {
        User user = users.save(TestData.user());
        Admin admin = new Admin();
        admin.setUser(user);
        admins.save(admin);
        otherAdminIds.add(user.getId());
    }

    @Given("every component is UP")
    public void everyComponentIsUp() {
        iOpenTheSystemHealthPage();
        assertThat(page.<String>path("status")).isEqualTo("UP");
    }

    // ----- When -----

    @When("I open the System Health page")
    public void iOpenTheSystemHealthPage() {
        page = given().get(SYSTEM_HEALTH);
        assertThat(page.statusCode()).isEqualTo(200);
    }

    @When("its status is checked")
    public void itsStatusIsChecked() {
        health.check();
    }

    /** The page asks again every 30 seconds; its last check is then 30 seconds old, so it is checked again. */
    @When("30 seconds pass")
    public void thirtySecondsPass() {
        clock.setInstant(NOW.plusSeconds(30));
        iOpenTheSystemHealthPage();
    }

    @Given("the database went DOWN")
    @When("the database goes DOWN")
    public void theDatabaseGoesDown() {
        clock.setInstant(NOW.plusSeconds(30));
        probes.down(SystemComponent.DATABASE);
        health.check();
    }

    @When("the database comes back UP")
    public void theDatabaseComesBackUp() {
        clock.setInstant(NOW.plusSeconds(90));
        probes.up(SystemComponent.DATABASE);
        health.check();
    }

    @When("they ask for the system health")
    public void theyAskForTheSystemHealth() {
        common.setResponse(given().get(SYSTEM_HEALTH));
    }

    @When("someone who is not logged in asks for the health check")
    public void someoneWhoIsNotLoggedInAsksForTheHealthCheck() {
        common.setResponse(given().get("/actuator/health"));
    }

    // ----- Then -----

    @Then("I see the backend, the database, Keycloak and the payment gateway, each with its status")
    public void iSeeEveryComponentWithItsStatus() {
        assertThat(page.<List<String>>path("components.name"))
                .containsExactly("Backend API", "Database", "Keycloak", "Payment gateway");
        assertThat(page.<List<String>>path("components.status")).containsOnly("UP");
        assertThat(page.<String>path("status")).isEqualTo("UP");
    }

    @Then("I see when each one was last checked")
    public void iSeeWhenEachOneWasLastChecked() {
        assertThat(page.<List<String>>path("components.checkedAt")).hasSize(4).containsOnly(NOW.toString());
    }

    @Then("the database is shown as DOWN, with the reason and since when")
    public void theDatabaseIsShownAsDown() {
        Map<String, Object> database = component("DATABASE");
        assertThat(database).containsEntry("status", "DOWN")
                .containsEntry("reason", "Connection refused")
                .containsEntry("since", NOW.toString());
    }

    @Then("the overall status is DOWN")
    public void theOverallStatusIsDown() {
        assertThat(page.<String>path("status")).isEqualTo("DOWN");
    }

    @Then("it is shown as DEGRADED")
    public void itIsShownAsDegraded() {
        iOpenTheSystemHealthPage();
        Map<String, Object> keycloak = component("KEYCLOAK");
        assertThat(keycloak).containsEntry("status", "DEGRADED");
        assertThat((String) keycloak.get("reason")).endsWith("slower than 2 s");
        assertThat(((Number) keycloak.get("responseTimeMs")).longValue()).isGreaterThan(2_000);
        assertThat(page.<String>path("status")).isEqualTo("DEGRADED");
    }

    @Then("the statuses are checked again without me reloading the page")
    public void theStatusesAreCheckedAgain() {
        assertThat(page.<String>path("checkedAt")).isEqualTo(NOW.plusSeconds(30).toString());
        assertThat(component("DATABASE")).containsEntry("status", "DOWN");
        // The new check is also in the last interval of the page's history of the last hour
        Response history = given().queryParam("window", "HOUR").get(SYSTEM_HEALTH + "/history");
        assertThat(history.<String>path("to")).isEqualTo(NOW.plusSeconds(30).toString());
        List<String> lastInterval = history.path("buckets[-1].components.findAll { it.component == 'DATABASE' }.worst");
        assertThat(lastInterval).containsExactly("DOWN");
    }

    @Then("every admin gets an in-app notification")
    public void everyAdminGetsAnInAppNotification() {
        List<UUID> everyAdmin = new ArrayList<>(otherAdminIds);
        everyAdmin.add(users.findByExternalId(common.loggedInExternalId()).orElseThrow().getId());
        for (UUID adminId : everyAdmin) {
            assertThat(notifications.findByUserIdOrderByCreatedAtDesc(adminId)).singleElement()
                    .satisfies(this::isAboutTheDatabaseGoingDown);
        }
        // The logged-in admin reads it as any notification
        Response mine = given().get("/api/v1/notifications");
        assertThat(mine.<List<String>>path("type")).containsExactly("SYSTEM_COMPONENT_DOWN");
    }

    @Then("the time it went down and the time it came back are recorded")
    public void theOutageIsRecorded() {
        Response outages = given().queryParam("window", "HOUR").get(OUTAGES);
        assertThat(outages.statusCode()).isEqualTo(200);
        assertThat(outages.<List<Map<String, Object>>>path("$")).singleElement().satisfies(outage -> {
            assertThat(outage).containsEntry("component", "DATABASE")
                    .containsEntry("reason", "Connection refused")
                    .containsEntry("startedAt", NOW.plusSeconds(30).toString())
                    .containsEntry("endedAt", NOW.plusSeconds(90).toString());
        });
    }

    @Then("they only get UP or DOWN, with no component details or secrets")
    public void theyOnlyGetUpOrDown() {
        Response response = common.response();
        assertThat(response.statusCode()).isEqualTo(200);
        // Besides the status, Actuator only names its probe groups (liveness, readiness): no component, no detail
        assertThat(response.<Map<String, Object>>path("$")).containsKey("status")
                .doesNotContainKeys("components", "details");
        assertThat(response.<Map<String, Object>>path("$").keySet()).isSubsetOf("status", "groups");
        assertThat(response.<String>path("status")).isIn("UP", "DOWN");
    }

    private Map<String, Object> component(String component) {
        List<Map<String, Object>> components = page.path("components");
        return components.stream()
                .filter(each -> component.equals(each.get("component")))
                .findFirst()
                .orElseThrow();
    }

    private void isAboutTheDatabaseGoingDown(Notification notification) {
        assertThat(notification.getType()).isEqualTo(NotificationType.SYSTEM_COMPONENT_DOWN);
        assertThat(notification.getMessage()).startsWith("Database is down since").endsWith("Connection refused.");
    }
}
