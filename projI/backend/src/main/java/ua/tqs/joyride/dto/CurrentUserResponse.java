package ua.tqs.joyride.dto;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.security.Role;

/**
 * The logged-in user's account. The web UI uses {@code roles} to choose which area to show, and an operator's
 * {@code companyId} for the pages of their company (e.g. its revenue, SCRUM-72).
 */
public record CurrentUserResponse(UUID id, String email, String firstName, String lastName, List<Role> roles,
        @Schema(description = "The operator's company; null for other users and for an operator an admin has not "
                + "given a company yet")
        UUID companyId) {

    public CurrentUserResponse {
        roles = List.copyOf(roles);
    }
}
