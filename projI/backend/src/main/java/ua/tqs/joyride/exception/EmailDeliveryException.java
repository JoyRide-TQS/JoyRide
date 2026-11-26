package ua.tqs.joyride.exception;

/**
 * The email service did not take an email (SCRUM-279). Its message holds no address, key or content. It never reaches
 * the API: emails are sent in the background.
 */
public class EmailDeliveryException extends RuntimeException {

    public EmailDeliveryException(String message) {
        super(message);
    }
}
