package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;
import java.time.LocalTime;

import com.fasterxml.jackson.annotation.JsonFormat;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A hub to register or the new values of a hub to edit. The company is never sent: it is the operator's own.
 * Opening hours are times of day in Europe/Lisbon time; a closing time earlier than the opening time means
 * the hub closes after midnight.
 */
public record HubRequest(
        @Schema(example = "Aveiro Hub")
        @NotBlank @Size(max = 255) String name,

        @Schema(example = "1 Synthetic Street, Aveiro")
        @NotBlank @Size(max = 255) String address,

        @Schema(example = "40.640600")
        @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") @Digits(integer = 3, fraction = 6) BigDecimal latitude,

        @Schema(example = "-8.653800")
        @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") @Digits(integer = 3, fraction = 6) BigDecimal longitude,

        @Schema(example = "10", description = "Maximum number of vehicles the hub can store (BR4)")
        @NotNull @Min(1) Integer maxVehicles,

        @Schema(type = "string", pattern = "HH:mm", example = "09:00")
        @JsonFormat(pattern = "HH:mm")
        @NotNull LocalTime openingHours,

        @Schema(type = "string", pattern = "HH:mm", example = "19:00",
                description = "Must differ from openingHours (BR31); earlier than it means after midnight")
        @JsonFormat(pattern = "HH:mm")
        @NotNull LocalTime closingHours) {
}
