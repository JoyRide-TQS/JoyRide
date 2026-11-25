package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import ua.tqs.joyride.service.operator.RulesOfUse;
import ua.tqs.joyride.service.operator.TripScheduleRules;

/**
 * The rules of use a trip's schedule must meet (SCRUM-70): its duration within the company's minimum and maximum
 * (AC8), and its whole time within the departure hub's opening hours (AC9), which may cross midnight (BR31). Times are
 * in the platform's time zone (Lisbon); the dates are in winter, when it equals UTC, except where it says summer.
 */
class TripScheduleRulesTest {

    private static final RulesOfUse RULES = RulesOfUse.defaults();

    @Nested
    class Defaults { // AC1

        @Test
        void areThePlatformsDefaults() {
            assertThat(RULES.minTripDuration()).isEqualTo(Duration.ofMinutes(30));
            assertThat(RULES.maxTripDuration()).isEqualTo(Duration.ofHours(8));
            assertThat(RULES.bookingCutoff()).isEqualTo(Duration.ofMinutes(30));
            assertThat(RULES.paymentHold()).isEqualTo(Duration.ofMinutes(15));
            assertThat(RULES.minEnergyLevel()).isEqualByComparingTo(new BigDecimal("30"));
            assertThat(RULES.turnaroundGap()).isEqualTo(Duration.ofMinutes(15));
        }
    }

    @Nested
    class TripDuration { // AC8

        @ParameterizedTest(name = "{0} min refused: {1}")
        @CsvSource({
            "29,  true",  // under the minimum
            "30,  false", // the minimum itself
            "480, false", // exactly the maximum (8 h)
            "481, true",  // 8 h 01 min
        })
        void mustBeWithinTheCompanysRange(long minutes, boolean refused) {
            Instant start = Instant.parse("2026-12-02T09:00:00Z");

            assertThat(TripScheduleRules.durationProblem(start, start.plus(Duration.ofMinutes(minutes)), RULES)
                    .isPresent()).isEqualTo(refused);
        }

        @Test
        void saysWhatTheRangeIs() {
            Instant start = Instant.parse("2026-12-02T09:00:00Z");

            assertThat(TripScheduleRules.durationProblem(start, start.plus(Duration.ofMinutes(29)), RULES))
                    .hasValueSatisfying(problem -> assertThat(problem)
                            .contains("between 30 min and 8 h"));
        }

        @Test
        void followsTheCompanysOwnRange() {
            RulesOfUse shortTrips = new RulesOfUse(Duration.ofMinutes(10), Duration.ofMinutes(60),
                    RULES.bookingCutoff(), RULES.paymentHold(), RULES.minEnergyLevel(), RULES.turnaroundGap());
            Instant start = Instant.parse("2026-12-02T09:00:00Z");

            assertThat(TripScheduleRules.durationProblem(start, start.plus(Duration.ofMinutes(10)), shortTrips))
                    .isEmpty();
            assertThat(TripScheduleRules.durationProblem(start, start.plus(Duration.ofMinutes(61)), shortTrips))
                    .isPresent();
        }
    }

    @Nested
    class OpeningHours { // AC9

        private static final LocalTime NINE = LocalTime.of(9, 0);
        private static final LocalTime SEVEN_PM = LocalTime.of(19, 0);

        @ParameterizedTest(name = "{0} to {1}: refused {2}")
        @CsvSource({
            "2026-12-02T17:00:00Z, 2026-12-02T19:00:00Z, false", // ends at closing time
            "2026-12-02T09:00:00Z, 2026-12-02T10:00:00Z, false", // starts at opening time
            "2026-12-02T17:00:00Z, 2026-12-02T19:01:00Z, true",  // ends after closing
            "2026-12-02T08:59:00Z, 2026-12-02T10:00:00Z, true",  // starts before opening
            "2026-12-02T18:00:00Z, 2026-12-03T10:00:00Z, true",  // runs through the night
        })
        void theWholeTripMustBeWithinTheHoursOfItsDay(Instant start, Instant end, boolean refused) {
            assertThat(TripScheduleRules.openingHoursProblem(start, end, NINE, SEVEN_PM).isPresent())
                    .isEqualTo(refused);
        }

        @Test
        void saysWhenTheHubIsOpen() {
            assertThat(TripScheduleRules.openingHoursProblem(Instant.parse("2026-12-02T08:59:00Z"),
                    Instant.parse("2026-12-02T10:00:00Z"), NINE, SEVEN_PM))
                    .hasValueSatisfying(problem -> assertThat(problem)
                            .contains("outside the hub's opening hours")
                            .contains("09:00").contains("19:00"));
        }

        @ParameterizedTest(name = "overnight hub, {0} to {1}: refused {2}")
        @CsvSource({
            "2026-12-02T22:00:00Z, 2026-12-03T01:00:00Z, false", // crosses midnight inside the hours
            "2026-12-03T00:30:00Z, 2026-12-03T02:00:00Z, false", // after midnight, in the night that began the day before
            "2026-12-02T18:00:00Z, 2026-12-02T19:00:00Z, false", // the evening
            "2026-12-02T01:00:00Z, 2026-12-02T03:00:00Z, true",  // closes at 02:00
            "2026-12-02T10:00:00Z, 2026-12-02T12:00:00Z, true",  // closed during the day
        })
        void aHubOpenPastMidnightTakesTripsThroughTheNight(Instant start, Instant end, boolean refused) { // BR31
            LocalTime sixPm = LocalTime.of(18, 0);
            LocalTime twoAm = LocalTime.of(2, 0);

            assertThat(TripScheduleRules.openingHoursProblem(start, end, sixPm, twoAm).isPresent()).isEqualTo(refused);
        }

        @Test
        void readsTheHoursInLisbonTimeInSummer() {
            // 09:00 in Lisbon in July is 08:00Z: a trip from 08:00Z to 09:00Z is from 09:00 to 10:00 local time
            assertThat(TripScheduleRules.openingHoursProblem(Instant.parse("2026-07-01T08:00:00Z"),
                    Instant.parse("2026-07-01T09:00:00Z"), NINE, SEVEN_PM)).isEmpty();
            assertThat(TripScheduleRules.openingHoursProblem(Instant.parse("2026-07-01T17:30:00Z"),
                    Instant.parse("2026-07-01T18:30:00Z"), NINE, SEVEN_PM)).isPresent(); // ends at 19:30 local
        }
    }
}
