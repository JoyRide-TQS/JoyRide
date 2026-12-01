package ua.tqs.joyride.adapter.health;

import org.springframework.stereotype.Component;

import ua.tqs.joyride.service.health.ComponentProbe;
import ua.tqs.joyride.service.health.SystemComponent;
import ua.tqs.joyride.service.payment.PaymentGatewayPort;

/**
 * Whether the payment gateway answers (SCRUM-46), through {@link PaymentGatewayPort}: Stripe, or the fake gateway,
 * which is always up.
 */
@Component
public class PaymentGatewayProbe implements ComponentProbe {

    private final PaymentGatewayPort gateway;

    public PaymentGatewayProbe(PaymentGatewayPort gateway) {
        this.gateway = gateway;
    }

    @Override
    public SystemComponent component() {
        return SystemComponent.PAYMENT_GATEWAY;
    }

    @Override
    public void probe() {
        gateway.checkReachable();
    }
}
