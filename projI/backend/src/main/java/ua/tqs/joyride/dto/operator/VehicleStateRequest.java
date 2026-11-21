package ua.tqs.joyride.dto.operator;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import ua.tqs.joyride.entity.operator.VehicleState;

/**
 * The state an operator wants a vehicle to have. Activating, deactivating and retiring are changes to
 * AVAILABLE, INACTIVE and RETIRED.
 */
public record VehicleStateRequest(
        @Schema(example = "INACTIVE", description = "RESERVED and IN_USE are set only by bookings, trips and rentals")
        @NotNull VehicleState state) {
}
