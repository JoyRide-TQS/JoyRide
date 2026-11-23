package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A stop of a trip's route (SCRUM-54): a named point on the map. The first stop is the departure point, the last the
 * arrival point.
 */
public record RouteStopDto(
        @Schema(example = "Canal Central")
        @NotBlank @Size(max = 255) String name,

        @Schema(example = "40.641100")
        @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") @Digits(integer = 3, fraction = 6) BigDecimal latitude,

        @Schema(example = "-8.653600")
        @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") @Digits(integer = 3, fraction = 6) BigDecimal longitude) {
}
