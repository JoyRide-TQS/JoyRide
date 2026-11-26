package ua.tqs.joyride.integration.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Notification;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.NotificationRepository;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.support.TestCurrentUserConfiguration;
import ua.tqs.joyride.support.TestCurrentUserProvider;

/**
 * REST API of in-app notifications (SCRUM-55): {@code GET /api/v1/notifications}, the logged-in user's own
 * notifications, newest first, and {@code PUT /api/v1/notifications/{id}/read} (SCRUM-65).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class})
class NotificationControllerIT {

    private static final String NOTIFICATIONS = "/api/v1/notifications";

    @LocalServerPort
    private int port;

    @Autowired
    private TestCurrentUserProvider currentUser;

    @Autowired
    private UserRepository users;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private TripRepository trips;

    @Autowired
    private NotificationRepository notifications;

    @Autowired
    private JdbcTemplate jdbc;

    private User me;
    private User someoneElse;
    private Trip trip;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.requestSpecification = new RequestSpecBuilder()
            .addHeader("Authorization", "Bearer " + TestCurrentUserProvider.BEARER_TOKEN).build();
        me = users.save(TestData.user());
        someoneElse = users.save(TestData.user());
        Company company = companies.save(TestData.company());
        trip = trips.save(TestData.trip(company, null, null));
    }

    @AfterEach
    void tearDown() {
        RestAssured.reset();
        currentUser.logOut();
        for (String table : List.of("notification", "trip", "users", "company")) {
            jdbc.update("delete from " + table);
        }
    }

    @Test
    void listsMyNotificationsNewestFirst() {
        notification(me, NotificationType.TRIP_RESCHEDULED, "The trip was rescheduled.", "2026-12-01T09:00:00Z");
        notification(me, NotificationType.TRIP_CANCELLED, "The trip was cancelled.", "2026-12-01T10:00:00Z");
        notification(someoneElse, NotificationType.TRIP_CANCELLED, "Not mine.", "2026-12-01T11:00:00Z");
        currentUser.logInAsTourist(me.getId());

        given().when().get(NOTIFICATIONS)
            .then().statusCode(200)
                .body("type", contains("TRIP_CANCELLED", "TRIP_RESCHEDULED"))
                .body("message", contains("The trip was cancelled.", "The trip was rescheduled."))
                .body("[0].tripId", equalTo(trip.getId().toString()))
                .body("[0].createdAt", equalTo("2026-12-01T10:00:00Z"));
    }

    @Test
    void anEmptyListWhenThereAreNone() {
        currentUser.logInAsTourist(me.getId());

        given().when().get(NOTIFICATIONS).then().statusCode(200).body("size()", equalTo(0));
    }

    @Test
    void requiresALoggedInUser() {
        given().when().get(NOTIFICATIONS).then().statusCode(401);
    }

    @Test
    void marksMyNotificationAsRead() {
        UUID read = notification(me, NotificationType.TRIP_CANCELLED, "Cancelled.", "2026-12-01T10:00:00Z");
        notification(me, NotificationType.TRIP_RESCHEDULED, "Rescheduled.", "2026-12-01T09:00:00Z");
        currentUser.logInAsTourist(me.getId());
        given().when().get(NOTIFICATIONS).then().body("read", contains(false, false));

        given().when().put(NOTIFICATIONS + "/" + read + "/read").then().statusCode(204);
        given().when().put(NOTIFICATIONS + "/" + read + "/read").then().statusCode(204);

        given().when().get(NOTIFICATIONS).then().body("read", contains(true, false));
    }

    @Test
    void someoneElsesNotificationIsNotFoundAndStaysUnread() {
        UUID theirs = notification(someoneElse, NotificationType.TRIP_CANCELLED, "Not mine.", "2026-12-01T10:00:00Z");
        currentUser.logInAsTourist(me.getId());

        given().when().put(NOTIFICATIONS + "/" + theirs + "/read").then().statusCode(404);

        currentUser.logInAsTourist(someoneElse.getId());
        given().when().get(NOTIFICATIONS).then().body("read", contains(false));
    }

    @Test
    void markingAsReadRequiresALoggedInUser() {
        given().when().put(NOTIFICATIONS + "/" + UUID.randomUUID() + "/read").then().statusCode(401);
    }

    private UUID notification(User user, NotificationType type, String message, String at) {
        Notification notification = new Notification();
        notification.setUser(user);
        notification.setTrip(trip);
        notification.setType(type);
        notification.setMessage(message);
        notification.setCreatedAt(Instant.parse(at));
        return notifications.save(notification).getId();
    }
}
