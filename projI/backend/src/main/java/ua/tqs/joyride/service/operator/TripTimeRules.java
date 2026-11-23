package ua.tqs.joyride.service.operator;

import java.time.Duration;
import java.time.Instant;

import ua.tqs.joyride.exception.BusinessRuleException;

/**
 * The rules on a trip's actual start and end (SCRUM-57), on the times only: never in the future (AC1, AC2, AC5), never
 * before the scheduled start (agreed with the PO), the end after the start, and a completed trip corrected only while it
 * ended less than 24 hours ago (AC4, AC6).
 */
public final class TripTimeRules {

    /** AC4, AC6: how long after a trip ended its times can still be corrected. */
    public static final Duration CORRECTION_PERIOD = Duration.ofHours(24);

    private TripTimeRules() {
    }

    /** AC5: the current time or a past time; {@code what} names the time in the message, e.g. "actual start". */
    public static void ensureNotInTheFuture(String what, Instant time, Instant now) {
        if (time.isAfter(now)) {
            throw new BusinessRuleException("The " + what + " cannot be in the future.");
        }
    }

    /** Agreed with the PO: a trip starts at or after its scheduled start. */
    public static void ensureNotBeforeScheduledStart(Instant scheduledStart, Instant actualStart) {
        if (actualStart.isBefore(scheduledStart)) {
            throw new BusinessRuleException("The actual start cannot be before the scheduled start.");
        }
    }

    public static void ensureEndAfterStart(Instant actualStart, Instant actualEnd) {
        if (!actualEnd.isAfter(actualStart)) {
            throw new BusinessRuleException("The actual end must be after the actual start.");
        }
    }

    /** AC6: a trip that ended 24 hours ago or more keeps its times. */
    public static void ensureCorrectionPeriodOpen(Instant actualEnd, Instant now) {
        if (!now.isBefore(actualEnd.plus(CORRECTION_PERIOD))) {
            throw new BusinessRuleException("The correction period has ended: a trip's times can only be corrected "
                    + "up to 24 hours after it ended.");
        }
    }
}
