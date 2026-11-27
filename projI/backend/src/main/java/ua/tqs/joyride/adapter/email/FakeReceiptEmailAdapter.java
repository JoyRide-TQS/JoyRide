package ua.tqs.joyride.adapter.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ua.tqs.joyride.service.payment.PaymentReceipt;
import ua.tqs.joyride.service.payment.ReceiptEmailPort;

/** {@code joyride.email.gateway=fake}, the default: nothing is sent and no request leaves the backend. */
public class FakeReceiptEmailAdapter implements ReceiptEmailPort {

    private static final Logger LOG = LoggerFactory.getLogger(FakeReceiptEmailAdapter.class);

    @Override
    public void send(String email, String name, PaymentReceipt receipt) {
        LOG.info("Fake email gateway: the receipt of payment {} was not emailed", receipt.paymentId());
    }
}
