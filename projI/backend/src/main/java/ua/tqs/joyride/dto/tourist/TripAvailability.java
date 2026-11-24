package ua.tqs.joyride.dto.tourist;

/**
 * Whether a trip of an itinerary can still be booked (SCRUM-60, AC10). A trip that changed after it was added is
 * shown with the reason, and the itinerary cannot be booked until the tourist substitutes it, removes it or discards
 * the itinerary. The reason is sent to the web UI, so it does not need to know these states.
 */
public enum TripAvailability {
    AVAILABLE(null),
    /** The company cancelled the trip. */
    CANCELLED("This trip was cancelled."),
    /** The trip lost its vehicle or its driver, so it is no longer offered to tourists (SCRUM-54 AC9). */
    NOT_OFFERED("This trip is no longer offered."),
    /** Bookings are closed: the trip started, or leaves in less than 30 minutes (BR12). */
    CLOSED("Bookings for this trip are closed."),
    /** Fewer seats left than the group of the itinerary (BR11). */
    FULL("Not enough seats left for your group.");

    private final String reason;

    TripAvailability(String reason) {
        this.reason = reason;
    }

    /** Why the trip cannot be booked; null when it can. */
    public String reason() {
        return reason;
    }
}
