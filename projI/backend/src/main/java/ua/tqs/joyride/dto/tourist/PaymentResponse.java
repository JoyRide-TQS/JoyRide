package ua.tqs.joyride.dto.tourist;

import java.math.BigDecimal;
import java.util.UUID;

import ua.tqs.joyride.entity.payment.PaymentStatus;

/**
 * An online payment (SCRUM-62).
 *
 * @param clientSecret what the web UI needs to let the tourist pay it with Stripe
 */
public record PaymentResponse(UUID id, BigDecimal amount, PaymentStatus status, String clientSecret) {
}
