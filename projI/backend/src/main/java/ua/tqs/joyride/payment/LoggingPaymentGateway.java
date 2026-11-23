package ua.tqs.joyride.payment;

import java.math.BigDecimal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import ua.tqs.joyride.entity.tourist.Booking;

/**
 * Stand-in adapter of {@link PaymentGateway} until Stripe is integrated (the payments story): it only logs the refunds
 * asked for. The Stripe adapter replaces it without changes to the business logic.
 */
@Component
public class LoggingPaymentGateway implements PaymentGateway {

    private static final Logger LOG = LoggerFactory.getLogger(LoggingPaymentGateway.class);

    @Override
    public void refund(Booking booking, BigDecimal amount) {
        LOG.info("Refund of {} EUR for booking {} requested; no payment provider is connected yet.", amount,
                booking.getId());
    }
}
