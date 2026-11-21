package ua.tqs.joyride.exception;

/**
 * Thrown when a request needs a logged-in user and there is none. Mapped to HTTP 401.
 */
public class AuthenticationRequiredException extends RuntimeException {

    public AuthenticationRequiredException() {
        super("You must be logged in to use this resource.");
    }
}
