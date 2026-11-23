package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.service.operator.MaintenanceSla;

/**
 * BR29: a ticket's SLA deadline depends on its priority (HIGH 4 h, MEDIUM 24 h, LOW 72 h), counted as plain elapsed
 * time from the opening (agreed with the PO), and BR30: a ticket is overdue only after its deadline, and meets its SLA
 * when closed by the deadline (SCRUM-67).
 */
class MaintenanceSlaTest {

    private static final Instant OPENED = Instant.parse("2026-12-01T10:00:00Z");

    @Nested
    class Deadline {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
            "HIGH,   2026-12-01T14:00:00Z", // AC2: 14:00 the same day
            "MEDIUM, 2026-12-02T10:00:00Z", // AC2: 10:00 the next day
            "LOW,    2026-12-04T10:00:00Z", // AC2: 10:00 three days later
        })
        void dependsOnThePriority(MaintenancePriority priority, Instant deadline) {
            assertThat(MaintenanceSla.deadline(OPENED, priority)).isEqualTo(deadline);
        }

        @Test
        void isPlainElapsedTimeAcrossTheChangeToWinterTime() {
            // Lisbon goes from 02:00 back to 01:00 on 2026-10-25: 24 h after 10:00 is 09:00 local time
            Instant opened = Instant.parse("2026-10-24T09:00:00Z");

            assertThat(MaintenanceSla.deadline(opened, MaintenancePriority.MEDIUM))
                    .isEqualTo(Instant.parse("2026-10-25T09:00:00Z"));
        }

        @Test
        void isPlainElapsedTimeAcrossTheChangeToSummerTime() {
            // Lisbon goes from 01:00 to 02:00 on 2026-03-29
            Instant opened = Instant.parse("2026-03-28T10:00:00Z");

            assertThat(MaintenanceSla.deadline(opened, MaintenancePriority.LOW))
                    .isEqualTo(Instant.parse("2026-03-31T10:00:00Z"));
        }

        @Test
        void keepsTheSecondsOfTheOpening() {
            Instant opened = Instant.parse("2026-12-01T10:00:59.123456Z");

            assertThat(MaintenanceSla.deadline(opened, MaintenancePriority.HIGH))
                    .isEqualTo(Instant.parse("2026-12-01T14:00:59.123456Z"));
        }

        @Test
        void needsAPriority() {
            assertThatThrownBy(() -> MaintenanceSla.deadline(OPENED, null))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    /** BR30 boundaries: exactly at the deadline is still on time; one second after is overdue. */
    @Nested
    class Overdue {

        private static final Instant DEADLINE = Instant.parse("2026-12-01T14:00:00Z");

        @Test
        void notBeforeTheDeadline() {
            assertThat(MaintenanceSla.isOverdue(DEADLINE, DEADLINE.minusSeconds(1))).isFalse();
        }

        @Test
        void notExactlyAtTheDeadline() {
            assertThat(MaintenanceSla.isOverdue(DEADLINE, DEADLINE)).isFalse();
        }

        @Test
        void oneSecondAfterTheDeadline() {
            assertThat(MaintenanceSla.isOverdue(DEADLINE, DEADLINE.plusSeconds(1))).isTrue();
        }
    }

    /** SCRUM-67, BR30: a ticket closed by its deadline meets its SLA. */
    @Nested
    class Met {

        private static final Instant DEADLINE = Instant.parse("2026-12-01T14:00:00Z");

        @Test
        void whenClosedBeforeTheDeadline() {
            assertThat(MaintenanceSla.isMet(DEADLINE, DEADLINE.minusSeconds(60))).isTrue();
        }

        @Test
        void whenClosedExactlyAtTheDeadline() { // AC2
            assertThat(MaintenanceSla.isMet(DEADLINE, DEADLINE)).isTrue();
        }

        @Test
        void notWhenClosedOneSecondAfterTheDeadline() { // AC3
            assertThat(MaintenanceSla.isMet(DEADLINE, DEADLINE.plusSeconds(1))).isFalse();
        }
    }
}
