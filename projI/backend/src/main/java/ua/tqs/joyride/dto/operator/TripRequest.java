package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * A pre-planned trip to create in the operator's company (SCRUM-54). The company is never sent: it is the operator's
 * own; the trip starts SCHEDULED, without vehicle or driver. The schedule (end after start, start not in the past) is
 * a business rule checked by the service.
 */
public record TripRequest(
        @Schema(example = "Ria at sunset")
        @NotBlank @Size(max = 255) String title,

        @Schema(description = "The departure hub: one of the operator's company")
        @NotNull UUID hubId,

        @Schema(description = "The stops in order: at least a departure point and an arrival point")
        @NotNull @Size(min = 2, message = "must have at least a departure point and an arrival point")
        List<@NotNull @Valid RouteStopDto> route,

        @Schema(example = "2026-12-02T16:00:00Z")
        @NotNull Instant scheduledStart,

        @Schema(example = "2026-12-02T17:30:00Z", description = "Must be after scheduledStart")
        @NotNull Instant scheduledEnd,

        @Schema(example = "20", description = "Number of seats")
        @NotNull @Positive Integer capacity,

        @Schema(example = "15.00", description = "Price per seat, in euros")
        @NotNull @Positive @Digits(integer = 8, fraction = 2) BigDecimal pricePerSeat) {
}
