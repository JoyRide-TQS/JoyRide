package ua.tqs.joyride.exception;

/**
 * Thrown when the logged-in user may not access a resource, e.g. data of another company (BR3).
 * Mapped to HTTP 403.
 */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
