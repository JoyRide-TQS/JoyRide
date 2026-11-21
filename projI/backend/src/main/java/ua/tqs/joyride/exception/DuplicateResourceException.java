package ua.tqs.joyride.exception;

/**
 * Thrown when a resource would duplicate one that must be unique, e.g. a hub name within a company.
 * Mapped to HTTP 409.
 */
public class DuplicateResourceException extends RuntimeException {

    public DuplicateResourceException(String message) {
        super(message);
    }
}
