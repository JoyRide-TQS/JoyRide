package ua.tqs.joyride.exception;

/**
 * Thrown when the identity provider (Keycloak) cannot be reached or fails while managing accounts.
 * Mapped to HTTP 502; the cause is logged, never sent to the client.
 */
public class IdentityProviderException extends RuntimeException {

    public IdentityProviderException(String message, Throwable cause) {
        super(message, cause);
    }

    public IdentityProviderException(String message) {
        super(message);
    }
}
