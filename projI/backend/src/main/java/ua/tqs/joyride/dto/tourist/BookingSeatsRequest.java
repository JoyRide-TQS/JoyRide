package ua.tqs.joyride.dto.tourist;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * New number of seats of an unpaid booking (SCRUM-59, AC7): the total, which can only go up.
 */
public record BookingSeatsRequest(@NotNull @Positive Integer seats) {
}
