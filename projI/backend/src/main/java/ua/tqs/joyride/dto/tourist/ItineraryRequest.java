package ua.tqs.joyride.dto.tourist;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Seats of the group of an itinerary (SCRUM-60), the same on every trip: to start it, or to change it.
 *
 * @param seats at least one; whether the group fits each trip is a business rule checked by the service (BR11, BR33)
 */
public record ItineraryRequest(@NotNull @Positive Integer seats) {
}
