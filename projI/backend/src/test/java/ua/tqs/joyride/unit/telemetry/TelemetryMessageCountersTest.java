package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters;
import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters.Kind;
import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters.Outcome;
import ua.tqs.joyride.service.telemetry.TelemetryOutcome;

/** The counter of telemetry messages (SCRUM-264): registered once, at 0, before the first message. */
class TelemetryMessageCountersTest {

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final TelemetryMessageCounters counters = new TelemetryMessageCounters(meters);

    @Test
    void everyCounterExistsAtZeroBeforeAnyMessage() {
        assertThat(meters.find("joyride.telemetry.messages").counters())
                .as("6 outcomes for readings, 6 for fault events, applied, ignored and invalid for replies to "
                        + "commands (SCRUM-429), and invalid for an unknown kind")
                .hasSize(16)
                .allSatisfy(counter -> assertThat(counter.count()).isZero());
    }

    @Test
    void countsByKindAndOutcomeWithLowerCaseTags() {
        counters.increment(Kind.FAULT_EVENT, TelemetryOutcome.UNKNOWN_VEHICLE);
        counters.increment(Kind.FAULT_EVENT, TelemetryOutcome.UNKNOWN_VEHICLE);
        counters.increment(Kind.UNKNOWN, Outcome.INVALID);

        assertThat(count("fault_event", "unknown_vehicle")).isEqualTo(2.0);
        assertThat(count("unknown", "invalid")).isEqualTo(1.0);
        assertThat(count("reading", "unknown_vehicle")).isZero();
    }

    /** SCRUM-429: a reply to a command never changes a vehicle, so it is never stale nor about an unknown one. */
    @Test
    void aReplyToACommandIsNeverStale() {
        assertThatThrownBy(() -> counters.increment(Kind.COMMAND_RESPONSE, Outcome.STALE))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aMessageOfUnknownKindCanOnlyBeInvalid() {
        assertThatThrownBy(() -> counters.increment(Kind.UNKNOWN, Outcome.APPLIED))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private double count(String kind, String outcome) {
        Counter counter = meters.get("joyride.telemetry.messages").tag("kind", kind).tag("outcome", outcome).counter();
        return counter.count();
    }
}
