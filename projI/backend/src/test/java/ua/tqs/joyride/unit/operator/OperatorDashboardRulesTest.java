package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.service.operator.OperatorDashboardRules;

/**
 * The pure rules of the operator's dashboard (SCRUM-69): which trips are today's and which are future ones (the
 * calendar day of the platform's time zone, shown as GMT in the web UI), which trips are flagged as missing a vehicle or
 * a driver (AC9), the vehicle count per state (AC3) and whether a ticket is assigned (AC10: there are no technician
 * records, so a ticket is "Assigned" once it is ASSIGNED or IN_PROGRESS).
 */
class OperatorDashboardRulesTest {

    /** 10:00 on 1 December, winter: the platform's day runs from 00:00Z to 24:00Z. */
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Nested
    class Today {

        @ParameterizedTest(name = "{0} today: {1}")
        @CsvSource({
            "2026-12-01T00:00:00Z, true",  // the first instant of the day
            "2026-12-01T09:59:59Z, true",  // earlier today (already started or over)
            "2026-12-01T23:59:59Z, true",  // the last second of the day
            "2026-12-02T00:00:00Z, false", // tomorrow
            "2026-11-30T23:59:59Z, false", // yesterday
        })
        void isTheCalendarDayOfNow(Instant scheduledStart, boolean today) {
            assertThat(OperatorDashboardRules.isToday(scheduledStart, NOW)).isEqualTo(today);
        }

        @Test
        void startsAndEndsAtMidnight() {
            assertThat(OperatorDashboardRules.startOfToday(NOW)).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
            assertThat(OperatorDashboardRules.startOfTomorrow(NOW)).isEqualTo(Instant.parse("2026-12-02T00:00:00Z"));
        }

        @Test
        void followsThePlatformsTimeZoneInSummer() {
            // In summer the platform's clock is one hour ahead of UTC: 23:30Z is already 00:30 the next day
            Instant summerMorning = Instant.parse("2026-07-01T10:00:00Z");

            assertThat(OperatorDashboardRules.startOfToday(summerMorning))
                .isEqualTo(Instant.parse("2026-06-30T23:00:00Z"));
            assertThat(OperatorDashboardRules.isToday(Instant.parse("2026-06-30T23:30:00Z"), summerMorning)).isTrue();
            assertThat(OperatorDashboardRules.isToday(Instant.parse("2026-07-01T23:30:00Z"), summerMorning)).isFalse();
        }
    }

    @Nested
    class Future {

        @Test
        void isAScheduledTripFromTomorrowOn() { // AC8
            assertThat(OperatorDashboardRules.isFuture(Instant.parse("2026-12-02T00:00:00Z"), TripState.SCHEDULED, NOW))
                .isTrue();
            assertThat(OperatorDashboardRules.isFuture(Instant.parse("2027-03-15T09:00:00Z"), TripState.SCHEDULED, NOW))
                .isTrue();
        }

        @Test
        void isNeverATripOfToday() {
            assertThat(OperatorDashboardRules.isFuture(Instant.parse("2026-12-01T23:59:59Z"), TripState.SCHEDULED, NOW))
                .isFalse();
        }

        @ParameterizedTest
        @EnumSource(value = TripState.class, names = "SCHEDULED", mode = EnumSource.Mode.EXCLUDE)
        void isOnlyAScheduledTrip(TripState state) { // AC8: future SCHEDULED trips
            assertThat(OperatorDashboardRules.isFuture(Instant.parse("2026-12-05T10:00:00Z"), state, NOW)).isFalse();
        }
    }

    @Nested
    class MissingAssignment { // AC9

        @Test
        void flagsAScheduledTripWithoutAVehicleOrADriver() {
            assertThat(OperatorDashboardRules.missingVehicle(TripState.SCHEDULED, false)).isTrue();
            assertThat(OperatorDashboardRules.missingDriver(TripState.SCHEDULED, false)).isTrue();
        }

        @Test
        void doesNotFlagWhatIsAssigned() {
            assertThat(OperatorDashboardRules.missingVehicle(TripState.SCHEDULED, true)).isFalse();
            assertThat(OperatorDashboardRules.missingDriver(TripState.SCHEDULED, true)).isFalse();
        }

        @ParameterizedTest
        @EnumSource(value = TripState.class, names = "SCHEDULED", mode = EnumSource.Mode.EXCLUDE)
        void neverFlagsATripThatCanNoLongerBeAssigned(TripState state) {
            assertThat(OperatorDashboardRules.missingVehicle(state, false)).isFalse();
            assertThat(OperatorDashboardRules.missingDriver(state, false)).isFalse();
        }
    }

    @Nested
    class VehicleCounts { // AC3

        @Test
        void countsEveryStateIncludingThoseWithNoVehicle() {
            Map<VehicleState, Long> counts = OperatorDashboardRules.countByState(List.of(
                VehicleState.AVAILABLE, VehicleState.AVAILABLE, VehicleState.RETIRED, VehicleState.UNDER_MAINTENANCE));

            assertThat(counts).containsOnlyKeys(VehicleState.values())
                .containsEntry(VehicleState.AVAILABLE, 2L)
                .containsEntry(VehicleState.RESERVED, 0L)
                .containsEntry(VehicleState.IN_USE, 0L)
                .containsEntry(VehicleState.UNDER_MAINTENANCE, 1L)
                .containsEntry(VehicleState.INACTIVE, 0L)
                .containsEntry(VehicleState.RETIRED, 1L);
        }

        @Test
        void areAllZeroWithoutVehicles() { // AC14
            assertThat(OperatorDashboardRules.countByState(List.of()))
                .containsOnlyKeys(VehicleState.values())
                .allSatisfy((state, count) -> assertThat(count).isZero());
        }

        @Test
        void keepTheOrderOfTheStates() {
            assertThat(OperatorDashboardRules.countByState(List.of(VehicleState.RETIRED)).keySet())
                .containsExactly(VehicleState.values());
        }
    }

    @Nested
    class TicketAssignment { // AC10

        @ParameterizedTest(name = "{0} assigned: {1}")
        @CsvSource({
            "OPEN,        false",
            "ASSIGNED,    true",
            "IN_PROGRESS, true",
        })
        void isAssignedFromTheMomentATechnicianTakesIt(MaintenanceTicketState state, boolean assigned) {
            assertThat(OperatorDashboardRules.isAssigned(state)).isEqualTo(assigned);
        }
    }
}
