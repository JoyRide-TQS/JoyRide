package ua.tqs.joyride.entity.operator;

import java.time.Duration;

/** How urgent a maintenance ticket is; it sets the ticket's SLA deadline (BR29). */
public enum MaintenancePriority {
    HIGH(Duration.ofHours(4)),
    MEDIUM(Duration.ofHours(24)),
    LOW(Duration.ofHours(72));

    private final Duration sla;

    MaintenancePriority(Duration sla) {
        this.sla = sla;
    }

    /** The time from the opening to the deadline, as plain elapsed time. */
    public Duration sla() {
        return sla;
    }
}
