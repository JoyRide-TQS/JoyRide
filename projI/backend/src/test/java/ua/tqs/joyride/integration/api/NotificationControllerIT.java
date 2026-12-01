package ua.tqs.joyride.integration.api;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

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
import ua.tqs.joyride.support.ApiFixtures;
import ua.tqs.joyride.support.ApiIntegrationTest;

/**
 * REST API of in-app notifications (SCRUM-55, SCRUM-65): {@code GET /api/v1/notifications} and
 * {@code PUT /api/v1/notifications/{id}/read}.
 */
@ApiIntegrationTest
@Transactional
class NotificationControllerIT {

    private static final String NOTIFICATIONS = "/api/v1/notifications";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApiFixtures fixtures;

    @Autowired
    private UserRepository users;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private TripRepository trips;

    @Autowired
    private NotificationRepository notifications;

    private User me;
    private User someoneElse;
    private Jwt myToken;
    private Jwt theirToken;
    private Trip trip;

    @BeforeEach
    void setUp() {
        me = users.save(TestData.user());
        someoneElse = users.save(TestData.user());
        myToken = fixtures.tokenFor(me, "TOURIST");
        theirToken = fixtures.tokenFor(someoneElse, "TOURIST");
        Company company = companies.save(TestData.company());
        trip = trips.save(TestData.trip(company, null, null));
    }

    @Test
    void listsOnlyMyNotificationsNewestFirst() throws Exception {
        mvc.perform(fixtures.as(myToken, get(NOTIFICATIONS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", empty()));

        notification(me, NotificationType.TRIP_RESCHEDULED, "The trip was rescheduled.", "2026-12-01T09:00:00Z");
        notification(me, NotificationType.TRIP_CANCELLED, "The trip was cancelled.", "2026-12-01T10:00:00Z");
        notification(someoneElse, NotificationType.TRIP_CANCELLED, "Not mine.", "2026-12-01T11:00:00Z");

        mvc.perform(fixtures.as(myToken, get(NOTIFICATIONS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].type", contains("TRIP_CANCELLED", "TRIP_RESCHEDULED")))
            .andExpect(jsonPath("$[*].message", contains("The trip was cancelled.", "The trip was rescheduled.")))
            .andExpect(jsonPath("$[0].tripId").value(trip.getId().toString()))
            .andExpect(jsonPath("$[0].createdAt").value("2026-12-01T10:00:00Z"));
    }

    @Test
    void marksMyNotificationAsReadIdempotentlyAndHidesOthers() throws Exception {
        UUID mine = notification(me, NotificationType.TRIP_CANCELLED, "Cancelled.", "2026-12-01T10:00:00Z");
        notification(me, NotificationType.TRIP_RESCHEDULED, "Rescheduled.", "2026-12-01T09:00:00Z");
        UUID theirs = notification(someoneElse, NotificationType.TRIP_CANCELLED, "Not mine.", "2026-12-01T10:00:00Z");

        mvc.perform(fixtures.as(myToken, put(NOTIFICATIONS + "/" + mine + "/read"))).andExpect(status().isNoContent());
        mvc.perform(fixtures.as(myToken, put(NOTIFICATIONS + "/" + mine + "/read"))).andExpect(status().isNoContent());
        mvc.perform(fixtures.as(myToken, get(NOTIFICATIONS)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].read", contains(true, false)));

        mvc.perform(fixtures.as(myToken, put(NOTIFICATIONS + "/" + theirs + "/read"))).andExpect(status().isNotFound());
        mvc.perform(fixtures.as(theirToken, get(NOTIFICATIONS)))
            .andExpect(jsonPath("$[*].read", contains(false)));
    }

    @Test
    void requiresALoggedInUser() throws Exception {
        mvc.perform(get(NOTIFICATIONS)).andExpect(status().isUnauthorized());
        mvc.perform(put(NOTIFICATIONS + "/" + UUID.randomUUID() + "/read")).andExpect(status().isUnauthorized());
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
