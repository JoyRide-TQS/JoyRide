package ua.tqs.joyride.exception;

/**
 * Thrown by services when a request is well formed but breaks a business rule
 * (Product Specification, section 3.2). Mapped to HTTP 422.
 */
public class BusinessRuleException extends RuntimeException {

    public BusinessRuleException(String message) {
        super(message);
    }
}
