package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import ua.tqs.joyride.entity.operator.FaultSeverity;
import ua.tqs.joyride.service.telemetry.FaultChange;
import ua.tqs.joyride.service.telemetry.FaultState;
import ua.tqs.joyride.service.telemetry.TelemetryRules;
import ua.tqs.joyride.service.telemetry.VehicleFaultEvent;

/** The rules of the fleet telemetry (SCRUM-264), without I/O: state only moves forward; faults are only recorded. */
class TelemetryRulesTest {

    private static final Instant T0 = Instant.parse("2026-12-05T10:00:00Z");
    private static final Instant T10 = Instant.parse("2026-12-05T10:00:10Z");
    private static final Instant T20 = Instant.parse("2026-12-05T10:00:20Z");

    private static final FaultState FLAT_TIRE_AT_T10 = new FaultState("FLAT_TIRE", FaultSeverity.WARNING, T10);

    /**
     * SCRUM-429 AC6: a vehicle on no trip in progress that reports itself unlocked at a hub is locked; one on a trip,
     * already locked, or riding between hubs (a lock would be refused with NOT_AT_HUB) is not.
     */
    @ParameterizedTest(name = "in use {0}, locked {1}, at a hub {2}: lock = {3}")
    @CsvSource({
        "false, false, true,  true",
        "true,  false, true,  false",
        "false, true,  true,  false",
        "false, false, false, false",
    })
    void aVehicleUnlockedAtAHubWithNoTripInProgressNeedsALock(boolean inUse, boolean locked, boolean atHub,
            boolean expected) {
        assertThat(TelemetryRules.needsLock(inUse, locked, atHub)).isEqualTo(expected);
    }

    @Nested
    class NewerReadings {

        @Test
        void theFirstReadingOfAVehicleIsNewer() {
            assertThat(TelemetryRules.isNewer(null, T0)).isTrue();
        }

        /** The last reading was at 10:00:10. The same moment again is a repeated (QoS 1) or retained message. */
        @ParameterizedTest(name = "reading at {0}: newer = {1}")
        @CsvSource({
            "2026-12-05T10:00:09.999Z, false",
            "2026-12-05T10:00:10Z,     false",
            "2026-12-05T10:00:10.001Z, true",
        })
        void onlyAReadingAfterTheLastOneIsNewer(Instant at, boolean newer) {
            assertThat(TelemetryRules.isNewer(T10, at)).isEqualTo(newer);
        }
    }

    @Nested
    class FaultFromAReading {

        @Test
        void aReadingWithoutAFaultClearsTheCurrentOne() {
            assertThat(TelemetryRules.afterReading(FLAT_TIRE_AT_T10, null, T20)).isEqualTo(FaultState.NONE);
        }

        @Test
        void aReadingWithTheCurrentFaultKeepsItsSeverityAndStart() {
            assertThat(TelemetryRules.afterReading(FLAT_TIRE_AT_T10, "FLAT_TIRE", T20)).isEqualTo(FLAT_TIRE_AT_T10);
        }

        @Test
        void aReadingWithANewFaultRecordsItFromTheReadingWithNoSeverityYet() {
            assertThat(TelemetryRules.afterReading(FaultState.NONE, "BRAKE_WEAR", T20))
                    .isEqualTo(new FaultState("BRAKE_WEAR", null, T20));
        }

        @Test
        void aReadingOlderThanTheCurrentFaultDoesNotClearIt() {
            FaultState overheatAtT20 = new FaultState("BATTERY_OVERHEAT", FaultSeverity.CRITICAL, T20);

            assertThat(TelemetryRules.afterReading(overheatAtT20, null, T10))
                    .as("the fault's event came after the reading").isEqualTo(overheatAtT20);
        }

        @Test
        void aReadingOlderThanTheCurrentFaultDoesNotReplaceIt() {
            FaultState overheatAtT20 = new FaultState("BATTERY_OVERHEAT", FaultSeverity.CRITICAL, T20);

            assertThat(TelemetryRules.afterReading(overheatAtT20, "FLAT_TIRE", T10)).isEqualTo(overheatAtT20);
        }

        @Test
        void aReadingAtTheMomentTheFaultStartedClearsIt() {
            assertThat(TelemetryRules.afterReading(FLAT_TIRE_AT_T10, null, T10)).isEqualTo(FaultState.NONE);
        }

        @Test
        void aReadingWithAnotherFaultReplacesTheCurrentOne() {
            assertThat(TelemetryRules.afterReading(FLAT_TIRE_AT_T10, "BATTERY_OVERHEAT", T20))
                    .isEqualTo(new FaultState("BATTERY_OVERHEAT", null, T20));
        }
    }

    /** One case per combination that changes the result. The last reading was at 10:00:10. */
    @Nested
    class FaultFromAnEvent {

        @Test
        void aRaisedFaultBecomesTheCurrentOne() {
            FaultState after = TelemetryRules.afterEvent(FaultState.NONE,
                    raised("BRAKE_WEAR", FaultSeverity.WARNING, T20), T10);

            assertThat(after).isEqualTo(new FaultState("BRAKE_WEAR", FaultSeverity.WARNING, T20));
        }

        @Test
        void aRaisedFaultOfAVehicleThatNeverReportedBecomesTheCurrentOne() {
            FaultState after = TelemetryRules.afterEvent(FaultState.NONE,
                    raised("BRAKE_WEAR", FaultSeverity.WARNING, T0), null);

            assertThat(after).isEqualTo(new FaultState("BRAKE_WEAR", FaultSeverity.WARNING, T0));
        }

        @Test
        void aRaisedFaultAtTheMomentOfTheLastReadingBecomesTheCurrentOne() {
            FaultState after = TelemetryRules.afterEvent(FaultState.NONE,
                    raised("BRAKE_WEAR", FaultSeverity.CRITICAL, T10), T10);

            assertThat(after).isEqualTo(new FaultState("BRAKE_WEAR", FaultSeverity.CRITICAL, T10));
        }

        @Test
        void aRaisedFaultOlderThanTheLastReadingIsIgnored() {
            FaultState after = TelemetryRules.afterEvent(FaultState.NONE,
                    raised("BRAKE_WEAR", FaultSeverity.WARNING, T0), T10);

            assertThat(after).as("a later reading already said the vehicle has no fault").isEqualTo(FaultState.NONE);
        }

        @Test
        void aRaisedFaultOlderThanTheCurrentFaultIsIgnored() {
            FaultState overheatAtT20 = new FaultState("BATTERY_OVERHEAT", FaultSeverity.CRITICAL, T20);

            FaultState after = TelemetryRules.afterEvent(overheatAtT20,
                    raised("FLAT_TIRE", FaultSeverity.WARNING, T10), T0);

            assertThat(after).as("the event arrived late: the vehicle's fault never moves back in time")
                    .isEqualTo(overheatAtT20);
        }

        @Test
        void aRaisedFaultOlderThanTheCurrentFaultOfAVehicleWithoutReadingsIsIgnored() {
            FaultState overheatAtT20 = new FaultState("BATTERY_OVERHEAT", FaultSeverity.CRITICAL, T20);

            assertThat(TelemetryRules.afterEvent(overheatAtT20, raised("FLAT_TIRE", FaultSeverity.WARNING, T10), null))
                    .isEqualTo(overheatAtT20);
        }

        @Test
        void aRaisedFaultNewerThanTheCurrentFaultReplacesIt() {
            FaultState after = TelemetryRules.afterEvent(FLAT_TIRE_AT_T10,
                    raised("BATTERY_OVERHEAT", FaultSeverity.CRITICAL, T20), T10);

            assertThat(after).isEqualTo(new FaultState("BATTERY_OVERHEAT", FaultSeverity.CRITICAL, T20));
        }

        @Test
        void theEventOfTheCurrentFaultAddsItsSeverityAndEarlierStart() {
            FaultState fromReading = new FaultState("FLAT_TIRE", null, T10);

            FaultState after = TelemetryRules.afterEvent(fromReading,
                    raised("FLAT_TIRE", FaultSeverity.WARNING, T0), T10);

            assertThat(after).isEqualTo(new FaultState("FLAT_TIRE", FaultSeverity.WARNING, T0));
        }

        @Test
        void aRepeatedEventOfTheCurrentFaultKeepsItsStart() {
            FaultState after = TelemetryRules.afterEvent(FLAT_TIRE_AT_T10,
                    raised("FLAT_TIRE", FaultSeverity.WARNING, T20), T20);

            assertThat(after).isEqualTo(FLAT_TIRE_AT_T10);
        }

        @Test
        void anEventWithoutSeverityKeepsTheKnownOne() {
            FaultState after = TelemetryRules.afterEvent(FLAT_TIRE_AT_T10, raised("FLAT_TIRE", null, T10), T10);

            assertThat(after).isEqualTo(FLAT_TIRE_AT_T10);
        }

        @Test
        void clearingTheCurrentFaultLeavesNone() {
            assertThat(TelemetryRules.afterEvent(FLAT_TIRE_AT_T10, cleared("FLAT_TIRE", T20), T10))
                    .isEqualTo(FaultState.NONE);
        }

        @Test
        void clearingTheCurrentFaultAtTheMomentItStartedLeavesNone() {
            assertThat(TelemetryRules.afterEvent(FLAT_TIRE_AT_T10, cleared("FLAT_TIRE", T10), T10))
                    .isEqualTo(FaultState.NONE);
        }

        @Test
        void aClearFromBeforeTheCurrentFaultStartedIsIgnored() {
            assertThat(TelemetryRules.afterEvent(FLAT_TIRE_AT_T10, cleared("FLAT_TIRE", T0), T10))
                    .as("it cleared an earlier occurrence of the fault")
                    .isEqualTo(FLAT_TIRE_AT_T10);
        }

        @Test
        void clearingAnotherFaultIsIgnored() {
            assertThat(TelemetryRules.afterEvent(FLAT_TIRE_AT_T10, cleared("BRAKE_WEAR", T20), T10))
                    .isEqualTo(FLAT_TIRE_AT_T10);
        }

        @Test
        void clearingAFaultOfAVehicleWithNoneIsIgnored() {
            assertThat(TelemetryRules.afterEvent(FaultState.NONE, cleared("BRAKE_WEAR", T20), T10))
                    .isEqualTo(FaultState.NONE);
        }
    }

    private static VehicleFaultEvent raised(String code, FaultSeverity severity, Instant at) {
        return new VehicleFaultEvent("RT-TUK-01", at, code, severity, FaultChange.RAISED);
    }

    private static VehicleFaultEvent cleared(String code, Instant at) {
        return new VehicleFaultEvent("RT-TUK-01", at, code, FaultSeverity.WARNING, FaultChange.CLEARED);
    }
}
