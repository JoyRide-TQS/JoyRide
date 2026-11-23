package ua.tqs.joyride.dto.tourist;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

/** A trip to add to the itinerary being built, or to put in place of one of its trips (SCRUM-60). */
public record ItineraryTripRequest(@NotNull UUID tripId) {
}
