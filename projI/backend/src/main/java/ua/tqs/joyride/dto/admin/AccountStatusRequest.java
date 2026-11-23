package ua.tqs.joyride.dto.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Activates or deactivates an account; a deactivated account cannot log in (SCRUM-48). */
public record AccountStatusRequest(
        @Schema(example = "false") @NotNull Boolean enabled) {
}
