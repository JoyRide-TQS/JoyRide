package ua.tqs.joyride.unit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.NotificationResponse;
import ua.tqs.joyride.entity.admin.Admin;
import ua.tqs.joyride.entity.Notification;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.admin.AdminRepository;
import ua.tqs.joyride.repository.NotificationRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.NotificationService;

/**
 * In-app notifications (SCRUM-55): a tourist is told about a change to a trip they booked, and reads their own
 * notifications, newest first.
 */
@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");

    @Mock
    private NotificationRepository notifications;

    @Mock
    private AdminRepository admins;

    @Mock
    private CurrentUserProvider currentUser;

    private NotificationService service;

    @BeforeEach
    void setUp() {
        service = new NotificationService(notifications, admins, currentUser, Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE));
    }

    @Test
    void notifiesTheTouristOfTheBookingAboutItsTrip() {
        User user = withId(new User());
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        Trip trip = withId(new Trip());
        Booking booking = withId(new Booking());
        booking.setTourist(tourist);
        booking.setTrip(trip);

        service.notifyTourist(booking, NotificationType.TRIP_CANCELLED, "The trip was cancelled.");

        verify(notifications).save(argThat(saved -> saved.getUser() == user && saved.getTrip() == trip
                && saved.getType() == NotificationType.TRIP_CANCELLED
                && "The trip was cancelled.".equals(saved.getMessage()) && NOW.equals(saved.getCreatedAt())));
    }

    /** SCRUM-46 AC5: every admin is told, without a trip. */
    @Test
    void notifiesEveryAdmin() {
        User first = withId(new User());
        User second = withId(new User());
        when(admins.findAll()).thenReturn(List.of(admin(first), admin(second)));

        service.notifyAdmins(NotificationType.SYSTEM_COMPONENT_DOWN, "Database is down.");

        verify(notifications, times(2)).save(argThat(saved -> saved.getTrip() == null
                && saved.getType() == NotificationType.SYSTEM_COMPONENT_DOWN
                && "Database is down.".equals(saved.getMessage()) && NOW.equals(saved.getCreatedAt())));
        verify(notifications).save(argThat(saved -> saved.getUser() == first));
        verify(notifications).save(argThat(saved -> saved.getUser() == second));
    }

    @Test
    void listsTheNotificationsOfTheLoggedInUserNewestFirst() {
        UUID userId = UUID.randomUUID();
        when(currentUser.currentUser()).thenReturn(new CurrentUser(userId, null, Set.of(Role.TOURIST)));
        Trip trip = withId(new Trip());
        Notification newer = notification(trip, NotificationType.TRIP_CANCELLED, "Cancelled.", NOW);
        Notification older = notification(trip, NotificationType.TRIP_RESCHEDULED, "Rescheduled.",
                NOW.minusSeconds(3600));
        when(notifications.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(newer, older));

        List<NotificationResponse> listed = service.listMine();

        assertThat(listed).extracting(NotificationResponse::type)
                .containsExactly(NotificationType.TRIP_CANCELLED, NotificationType.TRIP_RESCHEDULED);
        assertThat(listed.get(0).message()).isEqualTo("Cancelled.");
        assertThat(listed.get(0).tripId()).isEqualTo(trip.getId());
        assertThat(listed.get(0).createdAt()).isEqualTo(NOW);
    }

    @Test
    void marksMyNotificationAsRead() {
        UUID userId = UUID.randomUUID();
        when(currentUser.currentUser()).thenReturn(new CurrentUser(userId, null, Set.of(Role.TOURIST)));
        Notification mine = notification(withId(new Trip()), NotificationType.TRIP_CANCELLED, "Cancelled.", NOW);
        when(notifications.findByIdAndUserId(mine.getId(), userId)).thenReturn(Optional.of(mine));

        service.markRead(mine.getId());

        assertThat(mine.isRead()).isTrue();
    }

    @Test
    void aNotificationThatIsNotMineIsNotFound() {
        UUID userId = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        when(currentUser.currentUser()).thenReturn(new CurrentUser(userId, null, Set.of(Role.TOURIST)));
        when(notifications.findByIdAndUserId(id, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markRead(id)).isInstanceOf(ResourceNotFoundException.class);
    }

    private static Notification notification(Trip trip, NotificationType type, String message, Instant at) {
        Notification notification = withId(new Notification());
        notification.setTrip(trip);
        notification.setType(type);
        notification.setMessage(message);
        notification.setCreatedAt(at);
        return notification;
    }

    private static Admin admin(User user) {
        Admin admin = new Admin();
        admin.setUser(user);
        return admin;
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
