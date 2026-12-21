package ua.tqs.joyride.service.telemetry;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/**
 * The counter {@code joyride.telemetry.messages} (SCRUM-264, docs/OBSERVABILITY.md): the telemetry messages received,
 * by {@code kind} and {@code outcome}. Every counter is registered once, here, and starts at 0, so Prometheus sees it
 * before the first message.
 */
@Component
public class TelemetryMessageCounters {

    public static final String METRIC = "joyride.telemetry.messages";

    /** What a message was about; {@link #UNKNOWN} when its topic did not say. */
    public enum Kind {
        READING,
        FAULT_EVENT,
        /** A reply to a command (SCRUM-429): applied when it answers a command the backend sent, else ignored */
        COMMAND_RESPONSE,
        UNKNOWN
    }

    /** What became of it: in the services ({@link TelemetryOutcome}), or before them, in the adapter. */
    public enum Outcome {
        APPLIED,
        STALE,
        UNKNOWN_VEHICLE,
        /** A valid message the platform does not use, such as {@code LOCK_CHANGED} */
        IGNORED,
        /** It broke the source's contract */
        INVALID,
        /** It could not be recorded */
        FAILED
    }

    private final Map<Kind, Map<Outcome, Counter>> counters = new EnumMap<>(Kind.class);

    public TelemetryMessageCounters(MeterRegistry meters) {
        for (Kind kind : Kind.values()) {
            Map<Outcome, Counter> byOutcome = new EnumMap<>(Outcome.class);
            for (Outcome outcome : outcomesOf(kind)) {
                byOutcome.put(outcome, Counter.builder(METRIC)
                        .description("Telemetry messages received, by kind and outcome")
                        .tag("kind", tagOf(kind))
                        .tag("outcome", tagOf(outcome))
                        .register(meters));
            }
            counters.put(kind, byOutcome);
        }
    }

    /** A message of unknown kind can only be invalid; a reply is never about a vehicle's state, nor recorded. */
    private static Outcome[] outcomesOf(Kind kind) {
        return switch (kind) {
            case UNKNOWN -> new Outcome[] {Outcome.INVALID};
            case COMMAND_RESPONSE -> new Outcome[] {Outcome.APPLIED, Outcome.IGNORED, Outcome.INVALID};
            default -> Outcome.values();
        };
    }

    /** Counts one message. A message of unknown kind can only be invalid. */
    public void increment(Kind kind, Outcome outcome) {
        Counter counter = counters.get(kind).get(outcome);
        if (counter == null) {
            throw new IllegalArgumentException("No telemetry counter for " + kind + " " + outcome);
        }
        counter.increment();
    }

    /** Counts one message the services handled. */
    public void increment(Kind kind, TelemetryOutcome outcome) {
        increment(kind, Outcome.valueOf(outcome.name()));
    }

    private static String tagOf(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
