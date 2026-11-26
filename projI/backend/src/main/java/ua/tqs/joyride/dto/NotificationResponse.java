package ua.tqs.joyride.dto;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.Notification;
import ua.tqs.joyride.entity.NotificationType;

/** A notification of the logged-in user (SCRUM-55). */
public record NotificationResponse(
        UUID id,
        NotificationType type,
        String message,
        @Schema(description = "The trip it is about, if any")
        UUID tripId,
        Instant createdAt,
        @Schema(description = "Whether the user has read it")
        boolean read) {

    public static NotificationResponse from(Notification notification) {
        UUID tripId = notification.getTrip() == null ? null : notification.getTrip().getId();
        return new NotificationResponse(notification.getId(), notification.getType(), notification.getMessage(),
                tripId, notification.getCreatedAt(), notification.isRead());
    }
}
