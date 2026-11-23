package ua.tqs.joyride.service.tourist;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

import ua.tqs.joyride.exception.BusinessRuleException;

/**
 * What a cancelled booking gives back (SCRUM-61), with no state: BR16 (100% of what was paid when cancelled
 * {@link #FULL_REFUND_NOTICE} or more before the trip, 50% from {@link #HALF_REFUND_NOTICE}, nothing after; a trip
 * that already started cannot be cancelled), rounded down to the cent, and BR27 (what is refunded of a payment never
 * adds up to more than it). A booking whose trip the operator rescheduled is refunded in full, whatever the time left
 * (SCRUM-55 AC4).
 */
public final class RefundPolicy {

    public static final Duration FULL_REFUND_NOTICE = Duration.ofHours(24);
    public static final Duration HALF_REFUND_NOTICE = Duration.ofHours(2);

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    private RefundPolicy() {
    }

    /**
     * BR16: the percentage given back when the booking is cancelled {@code now}, for a trip leaving at
     * {@code departure}: 100, 50 or 0. Refused (a {@code BusinessRuleException}) once the trip started.
     */
    public static int percentFor(Instant departure, Instant now) {
        return percentFor(departure, now, false);
    }

    /**
     * The same, for a booking whose trip may have been rescheduled by the operator: then 100, whatever the time left
     * (SCRUM-55 AC4); a trip that already started is still refused.
     */
    public static int percentFor(Instant departure, Instant now, boolean rescheduled) {
        if (!now.isBefore(departure)) {
            throw new BusinessRuleException("This trip already started: it can no longer be cancelled.");
        }
        Duration notice = Duration.between(now, departure);
        if (rescheduled || notice.compareTo(FULL_REFUND_NOTICE) >= 0) {
            return 100;
        }
        return notice.compareTo(HALF_REFUND_NOTICE) >= 0 ? 50 : 0;
    }

    /** {@code percent} of {@code paid}, rounded down to the cent. */
    public static BigDecimal amount(BigDecimal paid, int percent) {
        return paid.multiply(BigDecimal.valueOf(percent)).divide(ONE_HUNDRED, 2, RoundingMode.DOWN);
    }

    /**
     * BR27: refused (a {@code BusinessRuleException}) when {@code refund}, added to what was already refunded of the
     * payment, is more than was paid.
     */
    public static void ensureWithinPaid(BigDecimal paid, BigDecimal alreadyRefunded, BigDecimal refund) {
        if (alreadyRefunded.add(refund).compareTo(paid) > 0) {
            throw new BusinessRuleException("A refund of " + refund + " EUR would give back more than the "
                    + paid + " EUR paid (" + alreadyRefunded + " EUR already refunded).");
        }
    }
}
