package ua.tqs.joyride.support;

import java.util.UUID;

import ua.tqs.joyride.exception.AuthenticationRequiredException;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * Test stand-in for the identity provider: a test chooses who is logged in. Nobody is logged in until it does.
 */
public class TestCurrentUserProvider implements CurrentUserProvider {

    private volatile CurrentUser user;

    public void logInAsOperatorOf(UUID companyId) {
        user = new CurrentUser(UUID.randomUUID(), companyId);
    }

    public void logOut() {
        user = null;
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
