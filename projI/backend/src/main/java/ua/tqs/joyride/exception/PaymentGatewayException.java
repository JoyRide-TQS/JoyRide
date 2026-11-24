package ua.tqs.joyride.exception;

/** The payment gateway (Stripe) could not be reached or refused a request; nothing was charged by this request. */
public class PaymentGatewayException extends RuntimeException {

    public PaymentGatewayException(String message, Throwable cause) {
        super(message, cause);
    }
}
