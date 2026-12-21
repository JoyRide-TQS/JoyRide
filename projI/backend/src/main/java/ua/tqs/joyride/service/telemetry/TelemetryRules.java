package ua.tqs.joyride.service.telemetry;

import java.time.Instant;

/**
 * The rules of the fleet telemetry (SCRUM-264), without I/O. Messages can arrive late, twice or out of order (MQTT
 * QoS 1, retained readings), so a vehicle's state only moves forward. A fault is only recorded, never acted on: it
 * does not change the vehicle's state nor open a maintenance ticket.
 */
public final class TelemetryRules {

    private TelemetryRules() {
    }

    /**
     * SCRUM-429 AC6: a vehicle that reports itself unlocked at a hub while it is on no trip in progress (not
     * {@code IN_USE}) must be locked. It covers a lock refused while the vehicle was still riding ({@code NOT_AT_HUB}),
     * and one that was lost or never sent, so a vehicle whose trip ended is never left unlocked. One riding between
     * hubs cannot be locked yet: the next reading at a hub tries again.
     */
    public static boolean needsLock(boolean inUse, boolean locked, boolean atHub) {
        return !inUse && !locked && atHub;
    }

    /** A reading is applied only if it is newer than the last one applied; the same moment again is a repeat. */
    public static boolean isNewer(Instant lastReadingAt, Instant at) {
        return lastReadingAt == null || at.isAfter(lastReadingAt);
    }

    /**
     * The fault after a newer reading that reports {@code code} (null: none). A reading carries the current fault, so
     * it also catches a fault event that was lost. A new fault from a reading has no severity until its event says. A
     * reading older than the current fault (raised by an event, which does not move {@code lastReadingAt}) leaves it.
     */
    public static FaultState afterReading(FaultState current, String code, Instant at) {
        if (!current.isNone() && at.isBefore(current.since())) {
            return current;
        }
        if (code == null) {
            return FaultState.NONE;
        }
        if (code.equals(current.code())) {
            return current;
        }
        return new FaultState(code, null, at);
    }

    /**
     * The fault after an event.
     * <ul>
     * <li>Raised, the current fault: adds the severity, and the start becomes the earlier of the two.</li>
     * <li>Raised, another fault: becomes the current fault, unless something later already replaced it: the event is
     * older than {@code lastReadingAt}, or than the current fault (fault events do not move
     * {@code lastReadingAt}).</li>
     * <li>Cleared, the current fault, not before it started: no fault.</li>
     * <li>Anything else (another fault cleared, or an old clear): no change.</li>
     * </ul>
     */
    public static FaultState afterEvent(FaultState current, VehicleFaultEvent event, Instant lastReadingAt) {
        boolean currentFault = event.faultCode().equals(current.code());
        if (event.change() == FaultChange.RAISED) {
            if (currentFault) {
                return new FaultState(current.code(),
                        event.severity() == null ? current.severity() : event.severity(),
                        event.at().isBefore(current.since()) ? event.at() : current.since());
            }
            boolean replacedByLaterReading = lastReadingAt != null && event.at().isBefore(lastReadingAt);
            boolean olderThanCurrentFault = !current.isNone() && event.at().isBefore(current.since());
            return replacedByLaterReading || olderThanCurrentFault ? current
                    : new FaultState(event.faultCode(), event.severity(), event.at());
        }
        boolean clearsIt = currentFault && !event.at().isBefore(current.since());
        return clearsIt ? FaultState.NONE : current;
    }
}
