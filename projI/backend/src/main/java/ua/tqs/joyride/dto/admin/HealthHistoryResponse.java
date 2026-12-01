package ua.tqs.joyride.dto.admin;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.service.health.ComponentStatus;
import ua.tqs.joyride.service.health.HealthHistory;
import ua.tqs.joyride.service.health.HistoryWindow;
import ua.tqs.joyride.service.health.SystemComponent;

/** The health of the platform over a window, in 120 equal intervals, oldest first (SCRUM-46). */
public record HealthHistoryResponse(HistoryWindow window, Instant from, Instant to, List<Bucket> buckets) {

    public static HealthHistoryResponse from(HealthHistory history) {
        return new HealthHistoryResponse(history.window(), history.from(), history.to(),
                history.buckets().stream().map(Bucket::from).toList());
    }

    /** One interval; with no components when it has no checks (e.g. before the backend started). */
    public record Bucket(Instant start, Instant end, List<Component> components) {

        static Bucket from(HealthHistory.Bucket bucket) {
            return new Bucket(bucket.start(), bucket.end(), bucket.components().stream().map(Component::from).toList());
        }
    }

    /** One component in one interval. */
    public record Component(
            SystemComponent component,
            @Schema(description = "Its average response time over the checks it answered, in ms; null when none")
            Long averageMs,
            @Schema(description = "Its slowest answer, in ms; null when it answered none")
            Long maxMs,
            @Schema(description = "Its worst status in the interval")
            ComponentStatus worst,
            @Schema(description = "How many checks the interval has")
            int checks) {

        static Component from(HealthHistory.ComponentSummary summary) {
            return new Component(summary.component(), summary.averageMs(), summary.maxMs(), summary.worst(),
                    summary.checks());
        }
    }
}
