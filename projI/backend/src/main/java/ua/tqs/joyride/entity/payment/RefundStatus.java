package ua.tqs.joyride.entity.payment;

/**
 * Where a {@link Refund} is (SCRUM-61): recorded with the cancellation and waiting to be sent to the payment provider
 * ({@code PENDING}), or taken by it ({@code SUCCEEDED}).
 */
public enum RefundStatus {
    PENDING,
    SUCCEEDED
}
