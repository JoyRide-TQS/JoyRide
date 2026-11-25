package ua.tqs.joyride.entity;

/**
 * What a notification is about (SCRUM-55). The values must match the CHECK constraint on {@code notification.type}.
 */
public enum NotificationType {
    /** A trip the tourist booked has a new schedule; they may cancel with a full refund */
    TRIP_RESCHEDULED,
    /** A trip the tourist booked was cancelled, and their booking with it */
    TRIP_CANCELLED,
    /** The operator corrected the actual start or end of a trip the tourist booked (SCRUM-57) */
    TRIP_TIMES_CORRECTED,
    /** The vehicle of a trip the tourist booked was taken out of service; the trip waits for another one (SCRUM-56) */
    TRIP_VEHICLE_WITHDRAWN,
    /** A component of the platform went down; sent to every admin (SCRUM-46) */
    SYSTEM_COMPONENT_DOWN
}
