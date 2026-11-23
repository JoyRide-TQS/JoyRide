package ua.tqs.joyride.service.operator;

import java.time.Instant;
import java.util.Objects;

import ua.tqs.joyride.entity.operator.MaintenancePriority;

/**
 * The SLA of a maintenance ticket (SCRUM-66): its deadline depends on its priority (BR29), counted as plain elapsed
 * time from the opening, and it is overdue only after the deadline; exactly at the deadline is still on time (BR30).
 */
public final class MaintenanceSla {

    private MaintenanceSla() {
    }

    public static Instant deadline(Instant openedAt, MaintenancePriority priority) {
        Objects.requireNonNull(priority, "priority");
        return openedAt.plus(priority.sla());
    }

    public static boolean isOverdue(Instant deadline, Instant now) {
        return now.isAfter(deadline);
    }

    /** BR30: a ticket meets its SLA when it is closed by its deadline, exactly at it included. */
    public static boolean isMet(Instant deadline, Instant closedAt) {
        return !isOverdue(deadline, closedAt);
    }
}
