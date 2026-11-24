package ua.tqs.joyride.dto.operator;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import ua.tqs.joyride.entity.operator.MaintenancePriority;

/** A maintenance ticket an operator opens for a vehicle of their company (SCRUM-66). */
public record MaintenanceTicketRequest(
        @Schema(description = "The damaged vehicle; it must be AVAILABLE, RESERVED or already UNDER_MAINTENANCE")
        @NotNull UUID vehicleId,

        @Schema(example = "Flat tyre")
        @NotBlank @Size(max = 255) String title,

        @Schema(example = "Front left tyre is flat", description = "Optional")
        @Size(max = 2000) String description,

        @Schema(example = "HIGH", description = "Sets the SLA deadline: HIGH 4 h, MEDIUM 24 h, LOW 72 h after the "
                + "opening (BR29)")
        @NotNull MaintenancePriority priority) {
}
