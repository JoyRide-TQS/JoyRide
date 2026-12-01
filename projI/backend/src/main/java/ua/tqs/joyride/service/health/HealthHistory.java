package ua.tqs.joyride.service.health;

import java.time.Instant;
import java.util.List;

/**
 * The health of the platform over a window (SCRUM-46), in equal intervals, oldest first.
 *
 * @param from    the start of the window
 * @param to      its end: now
 * @param buckets the intervals; one without checks (e.g. before the backend started) has no components
 */
public record HealthHistory(HistoryWindow window, Instant from, Instant to, List<Bucket> buckets) {

    public HealthHistory {
        buckets = List.copyOf(buckets);
    }

    /** One interval and its checks, per component. */
    public record Bucket(Instant start, Instant end, List<ComponentSummary> components) {

        public Bucket {
            components = List.copyOf(components);
        }
    }

    /**
     * One component in one interval.
     *
     * @param averageMs its average response time, over the checks it answered; null when it answered none
     * @param maxMs     its slowest answer; null when it answered none
     * @param worst     its worst status in the interval
     * @param checks    how many checks the interval has
     */
    public record ComponentSummary(
            SystemComponent component, Long averageMs, Long maxMs, ComponentStatus worst, int checks) {
    }
}
