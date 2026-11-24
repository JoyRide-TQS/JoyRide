package ua.tqs.joyride.exception;

/** A webhook call that cannot be trusted: no signature, or a signature that does not match the payload. */
public class InvalidWebhookException extends RuntimeException {

    public InvalidWebhookException(String message) {
        super(message);
    }

    public InvalidWebhookException(String message, Throwable cause) {
        super(message, cause);
    }
}
