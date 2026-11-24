package ua.tqs.joyride.support;

import java.util.Set;
import java.util.UUID;

import ua.tqs.joyride.exception.AuthenticationRequiredException;
import ua.tqs.joyride.security.AuthenticatedUser;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;

/**
 * Test stand-in for the identity provider: a test chooses who is logged in. Nobody is logged in until it does.
 * Requests still need a bearer token to pass the security chain: send {@link #BEARER_TOKEN}, which
 * {@link TestCurrentUserConfiguration} accepts.
 */
public class TestCurrentUserProvider implements CurrentUserProvider {

    /** The only access token accepted in tests that use this provider. */
    public static final String BEARER_TOKEN = "test-current-user-token";

    private volatile CurrentUser user;

    public void logInAsOperatorOf(UUID companyId) {
        user = new CurrentUser(UUID.randomUUID(), companyId, Set.of(Role.OPERATOR));
    }

    /** A tourist with this JoyRide user id, e.g. one whose bookings a test created (SCRUM-55 notifications). */
    public void logInAsTourist(UUID userId) {
        user = new CurrentUser(userId, null, Set.of(Role.TOURIST));
    }

    public void logOut() {
        user = null;
    }

    @Override
    public AuthenticatedUser authenticatedUser() {
        CurrentUser current = currentUser();
        return new AuthenticatedUser(current.userId().toString(), null, null, null, null, current.roles());
    }

    @Override
    public CurrentUser currentUser() {
        CurrentUser current = user;
        if (current == null) {
            throw new AuthenticationRequiredException();
        }
        return current;
    }
}
