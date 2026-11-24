package ua.tqs.joyride.dto.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Activates or deactivates a company, and with it the accounts of its operators (SCRUM-48). */
public record CompanyStatusRequest(
        @Schema(example = "false") @NotNull Boolean active) {
}
