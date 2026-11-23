package ua.tqs.joyride.service.tourist;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

/**
 * What a cancelled booking gives back (SCRUM-61), with no state: BR16 (100% of what was paid when cancelled
 * {@link #FULL_REFUND_NOTICE} or more before the trip, 50% from {@link #HALF_REFUND_NOTICE}, nothing after; a trip
 * that already started cannot be cancelled), rounded down to the cent, and BR27 (what is refunded of a payment never
 * adds up to more than it).
 */
public final class RefundPolicy {

    public static final Duration FULL_REFUND_NOTICE = Duration.ofHours(24);
    public static final Duration HALF_REFUND_NOTICE = Duration.ofHours(2);

    private RefundPolicy() {
    }

    /**
     * BR16: the percentage given back when the booking is cancelled {@code now}, for a trip leaving at
     * {@code departure}: 100, 50 or 0. Refused (a {@code BusinessRuleException}) once the trip started.
     */
    public static int percentFor(Instant departure, Instant now) {
        throw new UnsupportedOperationException("SCRUM-61: not implemented yet");
    }

    /** {@code percent} of {@code paid}, rounded down to the cent. */
    public static BigDecimal amount(BigDecimal paid, int percent) {
        throw new UnsupportedOperationException("SCRUM-61: not implemented yet");
    }

    /**
     * BR27: refused (a {@code BusinessRuleException}) when {@code refund}, added to what was already refunded of the
     * payment, is more than was paid.
     */
    public static void ensureWithinPaid(BigDecimal paid, BigDecimal alreadyRefunded, BigDecimal refund) {
        throw new UnsupportedOperationException("SCRUM-61: not implemented yet");
    }
}
