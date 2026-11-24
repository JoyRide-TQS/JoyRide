package ua.tqs.joyride.dto.operator;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** A correction of a trip's actual times (SCRUM-57): the start, the end or both; a time left out stays as it was. */
public record TripTimesRequest(
        @Schema(example = "2026-12-02T16:02:00Z", description = "The corrected actual start; null to keep it")
        Instant actualStart,
        @Schema(example = "2026-12-02T17:35:00Z",
                description = "The corrected actual end, only of a completed trip; null to keep it")
        Instant actualEnd) {
}
