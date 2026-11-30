package ua.tqs.joyride.entity.tourist;

/**
 * Where a tourist's itinerary is (SCRUM-60): being built ({@code DRAFT}, at most one per tourist), booked
 * ({@code BOOKED}, one booking per trip, each paid or expired on its own, BR15) or cancelled ({@code CANCELLED}: all
 * its bookings are, SCRUM-61).
 */
public enum ItineraryState {
    DRAFT,
    BOOKED,
    CANCELLED
}
