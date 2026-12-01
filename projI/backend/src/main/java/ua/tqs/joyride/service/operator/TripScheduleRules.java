package ua.tqs.joyride.service.operator;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Optional;

import ua.tqs.joyride.config.ClockConfig;

/**
 * The rules of use a trip's schedule must meet (SCRUM-70), on the schedule alone: its duration within the company's
 * minimum and maximum (AC8), and all of it within one opening of its departure hub (AC9). A hub whose closing time is
 * earlier than its opening time closes after midnight (BR31). Times of day are in the platform's time zone.
 */
public final class TripScheduleRules {

    private TripScheduleRules() {
    }

    /** AC8: the trip lasts at least the minimum and at most the maximum, both included. */
    public static Optional<String> durationProblem(Instant start, Instant end, RulesOfUse rules) {
        Duration duration = Duration.between(start, end);
        if (duration.compareTo(rules.minTripDuration()) >= 0 && duration.compareTo(rules.maxTripDuration()) <= 0) {
            return Optional.empty();
        }
        return Optional.of("The trip's duration must be between %s and %s; this one lasts %s.".formatted(
                format(rules.minTripDuration()), format(rules.maxTripDuration()), format(duration)));
    }

    /**
     * AC9: the trip starts at or after an opening of the hub and ends at or before the closing that follows it. The
     * opening may be the day before, for a hub open past midnight.
     */
    public static Optional<String> openingHoursProblem(Instant start, Instant end, LocalTime opening,
            LocalTime closing) {
        LocalDate day = LocalDate.ofInstant(start, ClockConfig.PLATFORM_ZONE);
        if (fitsOpeningOf(day, start, end, opening, closing) || fitsOpeningOf(day.minusDays(1), start, end, opening,
                closing)) {
            return Optional.empty();
        }
        return Optional.of("The trip is outside the hub's opening hours: it is open from %s to %s.".formatted(
                opening, closing));
    }

    private static boolean fitsOpeningOf(LocalDate day, Instant start, Instant end, LocalTime opening,
            LocalTime closing) {
        Instant opens = at(day, opening);
        Instant closes = at(closing.isAfter(opening) ? day : day.plusDays(1), closing);
        return !start.isBefore(opens) && !end.isAfter(closes);
    }

    private static Instant at(LocalDate day, LocalTime time) {
        return ZonedDateTime.of(day, time, ClockConfig.PLATFORM_ZONE).toInstant();
    }

    /** "45 min", "8 h", "1 h 30 min". */
    static String format(Duration duration) {
        long minutes = duration.toMinutes();
        long hours = minutes / 60;
        long rest = minutes % 60;
        if (hours == 0) {
            return rest + " min";
        }
        return rest == 0 ? hours + " h" : hours + " h " + rest + " min";
    }
}
