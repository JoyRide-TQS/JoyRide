package ua.tqs.joyride.support;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

/**
 * A fixed clock for tests: "now" is always the same instant, so results never depend on the day the tests run.
 * A scenario can move it to another instant ("Given it is ..."), e.g. to check BR12 (trips less than 30 minutes
 * from departure) at its exact boundary; {@link #reset()} puts it back at its starting instant.
 */
public class MutableClock extends Clock {

    private final Instant start;
    private final ZoneId zone;
    private volatile Instant instant;

    public MutableClock(Instant start, ZoneId zone) {
        this.start = start;
        this.zone = zone;
        this.instant = start;
    }

    public void setInstant(Instant instant) {
        this.instant = instant;
    }

    /** Back to the starting instant, after each scenario. */
    public void reset() {
        this.instant = start;
    }

    @Override
    public Instant instant() {
        return instant;
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId newZone) {
        return Clock.fixed(instant, newZone);
    }
}
