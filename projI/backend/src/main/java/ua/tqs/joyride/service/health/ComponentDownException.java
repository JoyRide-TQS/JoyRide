package ua.tqs.joyride.service.health;

/**
 * Thrown by a {@link ComponentProbe} with the reason the admin sees, e.g. "Answered with HTTP 503". The reason must
 * never contain a URL, a connection string, a key or a token (SCRUM-46 AC7).
 */
public class ComponentDownException extends RuntimeException {

    public ComponentDownException(String reason) {
        super(reason);
    }
}
