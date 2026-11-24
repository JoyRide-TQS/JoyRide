package ua.tqs.joyride.dto;

import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.security.Role;

/**
 * The logged-in user's account. The web UI uses {@code roles} to choose which area to show.
 */
public record CurrentUserResponse(UUID id, String email, String firstName, String lastName, List<Role> roles) {

    public CurrentUserResponse {
        roles = List.copyOf(roles);
    }
}
