package ua.tqs.joyride.dto.operator;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import ua.tqs.joyride.entity.TripState;

/** The state an operator sets on a trip (SCRUM-55): only CANCELLED. */
public record TripStateRequest(
        @Schema(example = "CANCELLED", description = "Only CANCELLED; a trip starts and ends by itself")
        @NotNull TripState state) {
}
