package ua.tqs.joyride.security;

/**
 * Port: who is calling the API. Controllers and services get the caller from here and never read
 * the access token (JWT) themselves, so a change of identity provider only changes the adapter.
 */
public interface CurrentUserProvider {

    /** The person behind the access token, as the identity provider describes them. */
    AuthenticatedUser authenticatedUser();

    /**
     * The caller's JoyRide ids. Their account must already exist: the web UI creates it right after login
     * with {@code GET /api/v1/users/me}.
     */
    CurrentUser currentUser();
}
