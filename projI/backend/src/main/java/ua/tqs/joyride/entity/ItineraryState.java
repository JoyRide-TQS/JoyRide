package ua.tqs.joyride.entity;

/**
 * Where a tourist's itinerary is (SCRUM-60): being built ({@code DRAFT}, at most one per tourist) or booked
 * ({@code BOOKED}, one booking per trip, each paid or expired on its own, BR15).
 */
public enum ItineraryState {
    DRAFT,
    BOOKED
}
