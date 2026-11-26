package ua.tqs.joyride.service.health;

import java.time.Duration;

/** How far back the System Health page looks (SCRUM-46): its response times and its outages. */
public enum HistoryWindow {
    HOUR(Duration.ofHours(1)),
    DAY(Duration.ofDays(1)),
    WEEK(Duration.ofDays(7));

    private final Duration duration;

    HistoryWindow(Duration duration) {
        this.duration = duration;
    }

    public Duration duration() {
        return duration;
    }
}
