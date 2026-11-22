package ua.tqs.joyride.dto.operator;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.VehicleCategory;

/**
 * The new values of a vehicle to edit (SCRUM-52). The code, the state and the telemetry are not editable, so they
 * are not part of the request (AC10); any such field sent is ignored.
 */
public record VehicleUpdateRequest(
        @Schema(example = "KART")
        @NotNull VehicleCategory type,

        @Schema(example = "ELECTRIC")
        @NotNull EnergyType energyType,

        @Schema(example = "B")
        @NotNull LicenceCategory licenceCategory,

        @Schema(example = "2", description = "At least the capacity of every scheduled trip of the vehicle")
        @NotNull @Min(1) Integer seatCapacity,

        @Schema(description = "A hub of the operator's company; another hub needs room for the vehicle (BR4)")
        @NotNull UUID hubId,

        @Schema(example = "Two-seat kart")
        @Size(max = 255) String description) {
}
