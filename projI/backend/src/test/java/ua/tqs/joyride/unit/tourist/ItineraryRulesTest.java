package ua.tqs.joyride.unit.tourist;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.service.tourist.ItineraryRules;

/**
 * BR13 (SCRUM-60): the trips of an itinerary do not overlap, have at least 15 minutes between them, are at most 10
 * and span at most 5 days, in Portuguese time. They may come from several companies.
 */
class ItineraryRulesTest {

    private static final Instant NINE = Instant.parse("2026-12-02T09:00:00Z");
    private static final Duration ONE_HOUR = Duration.ofHours(1);

    private final Trip morning = trip("Morning canal", NINE, NINE.plus(ONE_HOUR));

    @Test
    void anyTripFitsAnEmptyItinerary() {
        assertThatCode(() -> ItineraryRules.ensureFits(List.of(), morning)).doesNotThrowAnyException();
    }

    /** AC2. */
    @Test
    void refusesATripThatOverlapsAnotherByOneSecond() {
        Trip overlapping = startingAt(morning.getScheduledEnd().minusSeconds(1));

        assertThatThrownBy(() -> ItineraryRules.ensureFits(List.of(morning), overlapping))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("overlaps")
                .hasMessageContaining("Morning canal");
    }

    @Test
    void refusesATripInsideAnother() {
        Trip inside = trip("Inside", NINE.plus(Duration.ofMinutes(10)), NINE.plus(Duration.ofMinutes(20)));

        assertThatThrownBy(() -> ItineraryRules.ensureFits(List.of(morning), inside))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("overlaps");
    }

    /** AC3: the gap counts whether the new trip comes after or before the other one. */
    @ParameterizedTest(name = "{0} {1} -> accepted: {2}")
    @CsvSource({
        "after,  PT14M59S, false",
        "after,  PT15M,    true",
        "before, PT14M59S, false",
        "before, PT15M,    true",
    })
    void needsAtLeastFifteenMinutesBetweenTwoTrips(String side, Duration gap, boolean accepted) {
        Trip added = "after".equals(side)
                ? startingAt(morning.getScheduledEnd().plus(gap))
                : endingAt(morning.getScheduledStart().minus(gap));

        assertFits(List.of(morning), added, accepted);
    }

    /** A trip put between two others must leave the gap on both sides. */
    @Test
    void checksBothNeighboursOfATripInBetween() {
        Trip afternoon = trip("Afternoon train", NINE.plus(Duration.ofHours(4)), NINE.plus(Duration.ofHours(5)));
        Trip tooCloseToTheAfternoon = endingAt(afternoon.getScheduledStart().minus(Duration.ofMinutes(10)));

        assertThatThrownBy(() -> ItineraryRules.ensureFits(List.of(morning, afternoon), tooCloseToTheAfternoon))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("15 minutes")
                .hasMessageContaining("Afternoon train");
    }

    @Test
    void refusesTheSameTripTwice() {
        assertThatThrownBy(() -> ItineraryRules.ensureFits(List.of(morning), morning))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("already");
    }

    /** AC4. */
    @ParameterizedTest(name = "{0} trips already -> accepted: {1}")
    @CsvSource({"9, true", "10, false"})
    void hasAtMostTenTrips(int tripsAlready, boolean accepted) {
        List<Trip> trips = new ArrayList<>();
        Instant start = NINE;
        for (int i = 0; i < tripsAlready; i++) {
            trips.add(startingAt(start));
            start = start.plus(Duration.ofMinutes(90));
        }

        assertFits(trips, startingAt(start), accepted);
    }

    /** AC8: day 1 is the day of the first trip; the last trip may be on day 5. */
    @ParameterizedTest(name = "trip at {0} -> accepted: {1}")
    @CsvSource({
        "2026-12-06T22:00:00Z, true",
        "2026-12-07T00:30:00Z, false",
    })
    void spansAtMostFiveDays(Instant start, boolean accepted) {
        assertFits(List.of(morning), startingAt(start), accepted);
    }

    /** A trip earlier than the others moves day 1 back. */
    @Test
    void anEarlierTripCountsAsDayOne() {
        Trip lateOnDayFive = startingAt(Instant.parse("2026-12-06T10:00:00Z"));

        assertFits(List.of(morning, lateOnDayFive), startingAt(Instant.parse("2026-12-01T20:00:00Z")), false);
    }

    /** Days are Portuguese days: in summer, 23:30 UTC is already the next day in Lisbon. */
    @Test
    void countsDaysInPortugueseTime() {
        Trip july = startingAt(Instant.parse("2026-07-01T10:00:00Z"));
        Trip lateOnTheFifthInUtc = startingAt(Instant.parse("2026-07-05T23:30:00Z"));

        assertFits(List.of(july), lateOnTheFifthInUtc, false);
    }

    // ----- Helpers -----

    private static void assertFits(List<Trip> trips, Trip added, boolean accepted) {
        if (accepted) {
            assertThatCode(() -> ItineraryRules.ensureFits(trips, added)).doesNotThrowAnyException();
        } else {
            assertThatThrownBy(() -> ItineraryRules.ensureFits(trips, added))
                    .isInstanceOf(BusinessRuleException.class);
        }
    }

    private static Trip startingAt(Instant start) {
        return trip("Trip at " + start, start, start.plus(ONE_HOUR));
    }

    private static Trip endingAt(Instant end) {
        return trip("Trip until " + end, end.minus(ONE_HOUR), end);
    }

    private static Trip trip(String title, Instant start, Instant end) {
        Trip trip = new Trip();
        ReflectionTestUtils.setField(trip, "id", UUID.randomUUID());
        trip.setTitle(title);
        trip.setScheduledStart(start);
        trip.setScheduledEnd(end);
        return trip;
    }
}
