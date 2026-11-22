package ua.tqs.joyride.dto.tourist;

/**
 * Whether a trip of an itinerary can still be booked (SCRUM-60, AC10). A trip that changed after it was added is
 * shown with the reason, and the itinerary cannot be booked until the tourist substitutes it, removes it or discards
 * the itinerary.
 */
public enum TripAvailability {
    AVAILABLE,
    /** The company cancelled the trip. */
    CANCELLED,
    /** Bookings are closed: the trip started, or leaves in less than 30 minutes (BR12). */
    CLOSED,
    /** Fewer seats left than the group of the itinerary (BR11). */
    FULL
}
