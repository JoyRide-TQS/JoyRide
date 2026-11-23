package ua.tqs.joyride.entity.payment;

/**
 * Where an online payment is (SCRUM-62): started and waiting for Stripe ({@code PENDING}), paid and its bookings
 * confirmed ({@code SUCCEEDED}), declined ({@code FAILED}, the tourist can try again while the hold lasts, BR15), or
 * paid too late and given back ({@code REFUNDED}).
 */
public enum PaymentStatus {
    PENDING,
    SUCCEEDED,
    FAILED,
    REFUNDED
}
