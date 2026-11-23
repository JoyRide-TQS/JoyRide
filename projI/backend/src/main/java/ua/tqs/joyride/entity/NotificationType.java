package ua.tqs.joyride.entity;

/**
 * What a notification is about (SCRUM-55). The values must match the CHECK constraint on {@code notification.type}.
 */
public enum NotificationType {
    /** A trip the tourist booked has a new schedule; they may cancel with a full refund */
    TRIP_RESCHEDULED,
    /** A trip the tourist booked was cancelled, and their booking with it */
    TRIP_CANCELLED
}
