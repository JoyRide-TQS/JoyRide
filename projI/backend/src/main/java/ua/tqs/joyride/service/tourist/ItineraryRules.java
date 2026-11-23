package ua.tqs.joyride.service.tourist;

import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Stream;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.exception.BusinessRuleException;

/**
 * BR13 (SCRUM-60): the trips of an itinerary, possibly from several companies, come one after another: they do not
 * overlap and leave at least {@link #MIN_GAP} between them; there are at most {@link #MAX_TRIPS} of them, within
 * {@link #MAX_DAYS} days (Portuguese time, day 1 being the day of the first trip). Pure rules, no database.
 */
public final class ItineraryRules {

    /** Time to get from one trip to the next. */
    public static final Duration MIN_GAP = Duration.ofMinutes(15);
    public static final int MAX_TRIPS = 10;
    public static final int MAX_DAYS = 5;

    private ItineraryRules() {
    }

    /** Checks that {@code added} can join the itinerary's {@code trips}; the reason is in the exception otherwise. */
    public static void ensureFits(List<Trip> trips, Trip added) {
        if (trips.stream().anyMatch(trip -> trip.getId().equals(added.getId()))) {
            throw new BusinessRuleException("\"%s\" is already in your itinerary.".formatted(added.getTitle()));
        }
        if (trips.size() >= MAX_TRIPS) {
            throw new BusinessRuleException("An itinerary has at most %d trips.".formatted(MAX_TRIPS));
        }
        for (Trip trip : trips) {
            ensureApart(trip, added);
        }
        ensureWithinDays(trips, added);
    }

    private static void ensureApart(Trip trip, Trip added) {
        boolean overlaps = added.getScheduledStart().isBefore(trip.getScheduledEnd())
                && trip.getScheduledStart().isBefore(added.getScheduledEnd());
        if (overlaps) {
            throw new BusinessRuleException("\"%s\" overlaps \"%s\", which is already in your itinerary."
                    .formatted(added.getTitle(), trip.getTitle()));
        }
        Duration gap = added.getScheduledStart().isBefore(trip.getScheduledStart())
                ? Duration.between(added.getScheduledEnd(), trip.getScheduledStart())
                : Duration.between(trip.getScheduledEnd(), added.getScheduledStart());
        if (gap.compareTo(MIN_GAP) < 0) {
            throw new BusinessRuleException("There must be at least %d minutes between \"%s\" and \"%s\"."
                    .formatted(MIN_GAP.toMinutes(), trip.getTitle(), added.getTitle()));
        }
    }

    private static void ensureWithinDays(List<Trip> trips, Trip added) {
        List<LocalDate> days = Stream.concat(trips.stream(), Stream.of(added))
                .map(trip -> trip.getScheduledStart().atZone(ClockConfig.PLATFORM_ZONE).toLocalDate())
                .toList();
        LocalDate first = days.stream().min(LocalDate::compareTo).orElseThrow();
        LocalDate last = days.stream().max(LocalDate::compareTo).orElseThrow();
        if (ChronoUnit.DAYS.between(first, last) >= MAX_DAYS) {
            throw new BusinessRuleException("An itinerary spans at most %d days: \"%s\" would make it longer."
                    .formatted(MAX_DAYS, added.getTitle()));
        }
    }
}
