package ua.tqs.joyride.dto.operator;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import ua.tqs.joyride.entity.TripState;

/**
 * The state an operator sets on a trip: CANCELLED (SCRUM-55), or IN_PROGRESS and COMPLETED to start and end it by hand
 * at the time given (SCRUM-57).
 */
public record TripStateRequest(
        @Schema(example = "IN_PROGRESS", description = "CANCELLED, IN_PROGRESS (start) or COMPLETED (end)")
        @NotNull TripState state,
        @Schema(example = "2026-12-02T16:05:00Z", description = "When the trip actually started or ended: now or in "
                + "the past; required to start or end it, ignored to cancel it")
        Instant at) {
}
