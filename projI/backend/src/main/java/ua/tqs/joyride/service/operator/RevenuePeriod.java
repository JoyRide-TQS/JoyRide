package ua.tqs.joyride.service.operator;

import java.time.Instant;
import java.time.LocalDate;

import ua.tqs.joyride.config.ClockConfig;

/** The days of a revenue period, both included, in Lisbon time (SCRUM-72 AC4, BR32). */
public record RevenuePeriod(LocalDate from, LocalDate to) {

    /** Midnight in Lisbon at the start of the first day. */
    public Instant start() {
        return from.atStartOfDay(ClockConfig.PLATFORM_ZONE).toInstant();
    }

    /** Midnight in Lisbon after the last day (excluded). */
    public Instant end() {
        return to.plusDays(1).atStartOfDay(ClockConfig.PLATFORM_ZONE).toInstant();
    }
}
