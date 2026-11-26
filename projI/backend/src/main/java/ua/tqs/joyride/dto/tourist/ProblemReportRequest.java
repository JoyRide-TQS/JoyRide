package ua.tqs.joyride.dto.tourist;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A problem with the vehicle of a booking's trip (SCRUM-65); the vehicle is the trip's, never sent by the tourist. */
public record ProblemReportRequest(
        @Schema(example = "The left door does not close")
        @NotBlank @Size(max = 2000) String description) {
}
