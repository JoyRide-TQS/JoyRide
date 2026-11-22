package ua.tqs.joyride.dto.operator;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.VehicleCategory;

/**
 * A vehicle to register (SCRUM-52). The company is never sent: it is the operator's own. The state is never sent
 * either: a new vehicle starts INACTIVE.
 */
public record VehicleRequest(
        @Schema(example = "BUS-01", description = "Unique on the platform, ignoring case")
        @NotBlank @Size(max = 255) String code,

        @Schema(example = "TOURIST_TRAIN")
        @NotNull VehicleCategory type,

        @Schema(example = "DIESEL")
        @NotNull EnergyType energyType,

        @Schema(example = "D", description = "The driving licence a driver of this vehicle needs")
        @NotNull LicenceCategory licenceCategory,

        @Schema(example = "30")
        @NotNull @Min(1) Integer seatCapacity,

        @Schema(description = "A hub of the operator's company with room for another vehicle (BR4)")
        @NotNull UUID hubId,

        @Schema(example = "Red city train")
        @Size(max = 255) String description) {
}
