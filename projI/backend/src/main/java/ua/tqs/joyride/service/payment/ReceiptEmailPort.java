package ua.tqs.joyride.service.payment;

/**
 * Port: the email service that sends the tourist the receipt of a payment (SCRUM-279). The Payments service only knows
 * this interface; the adapters are the fake one (nothing is sent) and EmailJS.
 */
public interface ReceiptEmailPort {

    /**
     * Sends the receipt to this address.
     *
     * @param name how to greet the person; may be empty
     * @throws ua.tqs.joyride.exception.EmailDeliveryException if the email service did not take it
     */
    void send(String email, String name, PaymentReceipt receipt);
}
