package ua.tqs.joyride.security;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import ua.tqs.joyride.exception.AuthenticationRequiredException;

/**
 * Outside the {@code dev} profile, and until Keycloak is integrated, nobody can log in: every request that
 * needs a user is refused with 401. This keeps the API closed rather than open to anyone.
 */
@Component
@Profile("!dev")
public class NoCurrentUserProvider implements CurrentUserProvider {

    @Override
    public CurrentUser currentUser() {
        throw new AuthenticationRequiredException();
    }
}
