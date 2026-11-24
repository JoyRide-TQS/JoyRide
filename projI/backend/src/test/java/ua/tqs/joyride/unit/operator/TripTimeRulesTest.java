package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.service.operator.TripTimeRules;

/**
 * The rules on a trip's actual start and end (SCRUM-57), without the database: never in the future (AC1, AC2, AC5),
 * never before the scheduled start (agreed with the PO), the end after the start, and corrections of a completed trip
 * only while it ended less than 24 hours ago (AC4, AC6). Each boundary is checked on both sides.
 */
class TripTimeRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-02T18:00:00Z");
    private static final Instant SCHEDULED_START = Instant.parse("2026-12-02T16:00:00Z");

    /** AC1, AC2, AC5: the current time or a past time; never a time in the future. */
    @Nested
    class NotInTheFuture {

        @Test
        void acceptsTheCurrentTime() {
            assertThatCode(() -> TripTimeRules.ensureNotInTheFuture("actual start", NOW, NOW))
                    .doesNotThrowAnyException();
        }

        @Test
        void acceptsAPastTime() {
            assertThatCode(() -> TripTimeRules.ensureNotInTheFuture("actual start", NOW.minusSeconds(1), NOW))
                    .doesNotThrowAnyException();
        }

        @Test
        void refusesATimeOneSecondInTheFuture() {
            assertThatThrownBy(() -> TripTimeRules.ensureNotInTheFuture("actual end", NOW.plusSeconds(1), NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The actual end cannot be in the future.");
        }
    }

    /** Agreed with the PO: a trip starts at or after its scheduled start, never before. */
    @Nested
    class NotBeforeTheScheduledStart {

        @Test
        void acceptsTheScheduledStartItself() {
            assertThatCode(() -> TripTimeRules.ensureNotBeforeScheduledStart(SCHEDULED_START, SCHEDULED_START))
                    .doesNotThrowAnyException();
        }

        @Test
        void acceptsAStartAfterTheScheduledStart() {
            assertThatCode(() -> TripTimeRules.ensureNotBeforeScheduledStart(SCHEDULED_START,
                    SCHEDULED_START.plus(Duration.ofMinutes(5)))).doesNotThrowAnyException();
        }

        @Test
        void refusesAStartOneSecondBeforeTheScheduledStart() {
            assertThatThrownBy(() -> TripTimeRules.ensureNotBeforeScheduledStart(SCHEDULED_START,
                    SCHEDULED_START.minusSeconds(1)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The actual start cannot be before the scheduled start.");
        }
    }

    /** The actual end comes after the actual start. */
    @Nested
    class EndAfterStart {

        @Test
        void acceptsAnEndOneSecondAfterTheStart() {
            assertThatCode(() -> TripTimeRules.ensureEndAfterStart(SCHEDULED_START, SCHEDULED_START.plusSeconds(1)))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(longs = {0, -1, -3600})
        void refusesAnEndAtOrBeforeTheStart(long secondsAfterStart) {
            assertThatThrownBy(() -> TripTimeRules.ensureEndAfterStart(SCHEDULED_START,
                    SCHEDULED_START.plusSeconds(secondsAfterStart)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The actual end must be after the actual start.");
        }
    }

    /** AC4, AC6: a completed trip's times can be corrected while it ended less than 24 hours ago. */
    @Nested
    class CorrectionPeriod {

        @Test
        void lastsTwentyFourHours() {
            assertThat(TripTimeRules.CORRECTION_PERIOD).isEqualTo(Duration.ofHours(24));
        }

        @Test
        void isOpenRightAfterTheTripEnded() {
            assertThatCode(() -> TripTimeRules.ensureCorrectionPeriodOpen(NOW, NOW)).doesNotThrowAnyException();
        }

        @Test
        void isOpenOneSecondBeforeTwentyFourHours() {
            Instant ended = NOW.minus(Duration.ofHours(24)).plusSeconds(1);

            assertThatCode(() -> TripTimeRules.ensureCorrectionPeriodOpen(ended, NOW)).doesNotThrowAnyException();
        }

        @Test
        void hasEndedAtExactlyTwentyFourHours() {
            Instant ended = NOW.minus(Duration.ofHours(24));

            assertThatThrownBy(() -> TripTimeRules.ensureCorrectionPeriodOpen(ended, NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("The correction period has ended");
        }

        @Test
        void hasEndedMoreThanTwentyFourHoursLater() {
            Instant ended = NOW.minus(Duration.ofHours(30));

            assertThatThrownBy(() -> TripTimeRules.ensureCorrectionPeriodOpen(ended, NOW))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("The correction period has ended");
        }
    }

    /**
     * A trip that reached IN_PROGRESS or COMPLETED some other way (BDD steps, a data fix, the future simulator) may
     * have no actual start or end recorded: the operator gets a reason, not a server error.
     */
    @Nested
    class MissingTimes {

        @Test
        void anEndWithoutARecordedStartIsRefused() {
            Instant end = Instant.parse("2026-12-02T17:35:00Z");

            assertThatThrownBy(() -> TripTimeRules.ensureEndAfterStart(null, end))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The trip has no actual start recorded: give its actual start first.");
        }

        @Test
        void aCorrectionWithoutARecordedEndIsRefused() {
            Instant now = Instant.parse("2026-12-03T09:00:00Z");

            assertThatThrownBy(() -> TripTimeRules.ensureCorrectionPeriodOpen(null, now))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The trip has no actual end recorded, so its times can't be corrected.");
        }
    }
}
