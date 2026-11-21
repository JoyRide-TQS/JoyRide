package ua.tqs.joyride.security;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * JoyRide roles, kept as realm roles in Keycloak with the same name.
 * Keycloak puts them in the {@code realm_access.roles} claim of the access token.
 */
public enum Role {
    TOURIST,
    OPERATOR,
    ADMIN;

    private static final String REALM_ACCESS_CLAIM = "realm_access";
    private static final String ROLES_KEY = "roles";

    /** Spring Security authority for this role, as expected by {@code hasRole(...)}. */
    public String authority() {
        return "ROLE_" + name();
    }

    /**
     * JoyRide roles in the token. Other realm roles (e.g. Keycloak's {@code offline_access}) are ignored.
     */
    public static Set<Role> fromToken(Jwt token) {
        Set<Role> roles = EnumSet.noneOf(Role.class);
        Map<String, Object> realmAccess = token.getClaimAsMap(REALM_ACCESS_CLAIM);
        if (realmAccess == null || !(realmAccess.get(ROLES_KEY) instanceof Collection<?> names)) {
            return roles;
        }
        for (Object name : names) {
            for (Role role : values()) {
                if (role.name().equals(name)) {
                    roles.add(role);
                }
            }
        }
        return roles;
    }
}
