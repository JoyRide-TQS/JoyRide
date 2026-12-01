package ua.tqs.joyride.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.NotificationResponse;
import ua.tqs.joyride.entity.Notification;
import ua.tqs.joyride.entity.NotificationType;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.admin.AdminRepository;
import ua.tqs.joyride.repository.NotificationRepository;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * In-app notifications (SCRUM-55): what the platform tells a user, e.g. a tourist whose booked trip was rescheduled or
 * cancelled. Each user reads only their own, newest first.
 */
@Service
@Transactional
public class NotificationService {

    private final NotificationRepository notifications;
    private final AdminRepository admins;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, AdminRepository admins,
            CurrentUserProvider currentUser, Clock clock) {
        this.notifications = notifications;
        this.admins = admins;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** Tells the tourist of the booking about its trip. */
    public void notifyTourist(Booking booking, NotificationType type, String message) {
        Notification notification = notificationOf(booking.getTourist().getUser(), type, message);
        notification.setTrip(booking.getTrip());
        notifications.save(notification);
    }

    /**
     * Tells every admin, e.g. that a component of the platform went down (SCRUM-46). Only admins who have opened
     * JoyRide at least once have a JoyRide account to be told in.
     */
    public void notifyAdmins(NotificationType type, String message) {
        admins.findAll().forEach(admin -> notifications.save(notificationOf(admin.getUser(), type, message)));
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> listMine() {
        return notifications.findByUserIdOrderByCreatedAtDesc(currentUser.currentUser().userId()).stream()
                .map(NotificationResponse::from)
                .toList();
    }

    /** Marks the user's own notification as read (SCRUM-65); marking it again changes nothing. */
    public void markRead(UUID id) {
        notifications.findByIdAndUserId(id, currentUser.currentUser().userId())
                .orElseThrow(() -> new ResourceNotFoundException("Notification " + id + " not found."))
                .setRead(true);
    }

    private Notification notificationOf(User user, NotificationType type, String message) {
        Notification notification = new Notification();
        notification.setUser(user);
        notification.setType(type);
        notification.setMessage(message);
        notification.setCreatedAt(clock.instant());
        return notification;
    }
}
