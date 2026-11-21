package ua.tqs.joyride.security;

import java.util.Set;
import java.util.UUID;

/**
 * The caller as JoyRide knows them: the ids services need to apply their rules
 * (e.g. an operator only sees their own company's data, BR3).
 *
 * @param userId    id of the JoyRide user
 * @param companyId id of the operator's company; null for other users, or until an admin assigns one
 * @param roles     JoyRide roles in the access token
 */
public record CurrentUser(UUID userId, UUID companyId, Set<Role> roles) {

    public CurrentUser {
        roles = Set.copyOf(roles);
    }

    public boolean hasRole(Role role) {
        return roles.contains(role);
    }
}
