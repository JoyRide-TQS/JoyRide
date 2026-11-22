package ua.tqs.joyride.dto.operator;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One choice of a vehicle field (type, energy type or licence category), for the operator's vehicle form.
 *
 * @param value what the API takes and returns for the field
 * @param label what the web UI shows
 */
public record VehicleOptionResponse(
        @Schema(example = "D") String value,
        @Schema(example = "D – passenger vehicles (buses)") String label) {
}
