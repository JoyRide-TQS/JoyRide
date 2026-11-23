package ua.tqs.joyride.dto.admin;

import java.util.Set;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;

import ua.tqs.joyride.security.Role;

/** The roles an account must have from now on (SCRUM-48). */
public record AccountRolesRequest(
        @Schema(description = "Any of TOURIST, OPERATOR and ADMIN; at least one")
        @NotEmpty Set<Role> roles,

        @Schema(description = "The operator's company; required with the OPERATOR role, ignored without it")
        UUID companyId) {
}
