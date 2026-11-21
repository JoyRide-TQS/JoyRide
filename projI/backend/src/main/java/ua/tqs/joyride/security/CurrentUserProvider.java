package ua.tqs.joyride.security;

import ua.tqs.joyride.exception.AuthenticationRequiredException;

/**
 * Port that gives services the logged-in user (Product Specification, section 4.3), so they never read
 * JWT claims themselves. The Keycloak adapter will implement it; until then, see
 * {@link DevCurrentUserProvider} and {@link NoCurrentUserProvider}.
 */
public interface CurrentUserProvider {

    /**
     * @return the logged-in user
     * @throws AuthenticationRequiredException when nobody is logged in
     */
    CurrentUser currentUser();
}
