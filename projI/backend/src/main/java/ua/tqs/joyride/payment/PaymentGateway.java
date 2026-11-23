package ua.tqs.joyride.payment;

import java.math.BigDecimal;

import ua.tqs.joyride.entity.tourist.Booking;

/**
 * The port to the online payment provider (Stripe). The business logic only talks to this interface, so the provider
 * can be replaced, or faked in tests, without changing it.
 */
public interface PaymentGateway {

    /** Gives the tourist back this amount of the booking's online payment (SCRUM-55: a cancelled trip). */
    void refund(Booking booking, BigDecimal amount);
}
