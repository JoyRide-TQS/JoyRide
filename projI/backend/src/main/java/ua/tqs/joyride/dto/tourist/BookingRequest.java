package ua.tqs.joyride.dto.tourist;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Seats a tourist wants to book on a trip (SCRUM-59).
 *
 * @param seats at least one (AC2); the upper limits are business rules checked by the service (BR11, BR33)
 */
public record BookingRequest(@NotNull UUID tripId, @NotNull @Positive Integer seats) {
}
