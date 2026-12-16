package ua.tqs.joyride.simulator.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * SCRUM-432: the simulated fleet. A vehicle the platform gives starts parked and locked at its last place; unlocked
 * with its trip's route, it rides the route's stops in order and goes back to its hub; it is locked when still and
 * refused while riding.
 */
class FleetTest {

    private static final Instant NOW = Instant.parse("2026-12-15T17:00:00Z");
    /** 36 km/h is 10 m a second: easy to follow. */
    private static final Settings SETTINGS = new Settings(36, 1, 2, 0, Duration.ofMinutes(10), 25);
    private static final Hub RIA = new Hub("hub-ria", new GeoPoint(40.6411, -8.6536));
    /** About 500 m north of the hub, then 500 m further. */
    private static final GeoPoint STOP_1 = new GeoPoint(40.6456, -8.6536);
    private static final GeoPoint STOP_2 = new GeoPoint(40.6501, -8.6536);

    private Fleet fleet;

    @BeforeEach
    void setUp() {
        fleet = new Fleet(SETTINGS, new Random(1));
        fleet.apply(List.of(new FleetEntry("RT-TUK-01", "ELECTRIC", 80.0, null, RIA, null)), NOW);
    }

    @Nested
    class TheFleetFromThePlatform {

        @Test
        void aNewVehicleStartsParkedAndLockedAtItsHub() {
            Reading reading = only(fleet.tick(NOW, Duration.ZERO).readings());

            assertThat(reading).isEqualTo(new Reading("RT-TUK-01", NOW, 80.0, true, RIA.position(), "hub-ria", 0,
                    null));
        }

        @Test
        void aNewVehicleStartsAtItsLastPositionWithItsFault() {
            fleet.apply(List.of(new FleetEntry("RT-MOL-01", "ELECTRIC", null, STOP_1, RIA, "FLAT_TIRE")), NOW);

            SimulatedVehicle vehicle = fleet.vehicle("RT-MOL-01").orElseThrow();
            assertThat(vehicle.position()).isEqualTo(STOP_1);
            assertThat(vehicle.battery()).as("full when never reported").isEqualTo(100);
            assertThat(vehicle.fault()).hasValueSatisfying(fault -> {
                assertThat(fault.code()).isEqualTo("FLAT_TIRE");
                assertThat(fault.severity()).isEqualTo("WARNING");
            });
        }

        @Test
        void aVehicleWithNoPlaceIsLeftOut() {
            Fleet.Changes changes = fleet.apply(List.of(
                    new FleetEntry("RT-TUK-01", "ELECTRIC", 80.0, null, RIA, null),
                    new FleetEntry("RT-MOL-02", null, 50.0, null, null, null)), NOW);

            assertThat(changes.added()).isEmpty();
            assertThat(fleet.vehicle("RT-MOL-02")).isEmpty();
        }

        @Test
        void aKnownVehicleKeepsItsOwnState() {
            fleet.command("RT-TUK-01", "unlock", List.of(STOP_1), null, NOW);
            fleet.tick(NOW.plusSeconds(10), Duration.ofSeconds(10));

            Fleet.Changes changes = fleet.apply(
                    List.of(new FleetEntry("RT-TUK-01", "ELECTRIC", 10.0, null, RIA, null)), NOW);

            assertThat(changes.added()).isEmpty();
            assertThat(changes.removed()).isEmpty();
            SimulatedVehicle vehicle = fleet.vehicle("RT-TUK-01").orElseThrow();
            assertThat(vehicle.mode()).isEqualTo(Mode.RIDING);
            assertThat(vehicle.battery()).isGreaterThan(79);
            assertThat(fleet.size()).isEqualTo(1);
        }

        @Test
        void aParkedVehicleMovedToAnotherHubIsTakenThere() {
            Hub estacao = new Hub("hub-estacao", new GeoPoint(40.6437, -8.6408));

            fleet.apply(List.of(new FleetEntry("RT-TUK-01", "ELECTRIC", 80.0, null, estacao, null)), NOW);

            assertThat(only(fleet.tick(NOW, Duration.ZERO).readings()).hubId()).isEqualTo("hub-estacao");
        }

        /** The simulator restarted during the trip: the vehicle rides on from the stop nearest to it. */
        @Test
        void aNewVehicleOnATripRidesOnFromTheNearestStop() {
            GeoPoint nearStop2 = new GeoPoint(40.6500, -8.6536);
            fleet.apply(List.of(new FleetEntry("RT-MOL-05", "ELECTRIC", 70.0, nearStop2, RIA, null,
                    List.of(STOP_1, STOP_2))), NOW);

            SimulatedVehicle vehicle = fleet.vehicle("RT-MOL-05").orElseThrow();
            assertThat(vehicle.mode()).isEqualTo(Mode.RIDING);
            assertThat(vehicle.route()).containsExactly(STOP_2, RIA.position());
            assertThat(fleet.command("RT-MOL-05", "unlock", List.of(STOP_1, STOP_2), null, NOW))
                    .as("the trip's own unlock, arriving late, changes nothing").isEqualTo(CommandResult.COMPLETED);
            assertThat(vehicle.route()).containsExactly(STOP_2, RIA.position());
        }

        @Test
        void aVehicleNoLongerGivenLeavesTheFleetAndStopsReporting() {
            Fleet.Changes changes = fleet.apply(
                    List.of(new FleetEntry("RT-MOL-01", "ELECTRIC", 90.0, null, RIA, null)), NOW);

            assertThat(changes.added()).containsExactly("RT-MOL-01");
            assertThat(changes.removed()).containsExactly("RT-TUK-01");
            assertThat(fleet.vehicle("RT-TUK-01")).isEmpty();
            assertThat(fleet.tick(NOW, Duration.ZERO).readings()).extracting(Reading::vehicleId)
                    .containsExactly("RT-MOL-01");
        }

        @Test
        void anEmptyFleetRemovesEveryVehicle() {
            Fleet.Changes changes = fleet.apply(List.of(), NOW);

            assertThat(changes.removed()).containsExactly("RT-TUK-01");
            assertThat(fleet.size()).isZero();
        }

        @Test
        void aRemovedVehicleNoLongerAnswersCommands() {
            fleet.apply(List.of(), NOW);

            assertThat(fleet.command("RT-TUK-01", "ping", null, null, NOW))
                    .isEqualTo(CommandResult.rejected("UNKNOWN_VEHICLE"));
        }
    }

    @Nested
    class Unlock {

        @Test
        void withARouteTheVehicleRidesItsStopsInOrderThenBackToItsHub() {
            assertThat(fleet.command("RT-TUK-01", "unlock", List.of(STOP_1, STOP_2), null, NOW))
                    .isEqualTo(CommandResult.COMPLETED);

            Reading riding = only(fleet.tick(NOW.plusSeconds(10), Duration.ofSeconds(10)).readings());
            assertThat(riding.locked()).isFalse();
            assertThat(riding.hubId()).isNull();
            assertThat(riding.speedKmh()).isEqualTo(36);
            assertThat(RIA.position().metresTo(riding.position())).isCloseTo(100, within(1.0));
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().route()).containsExactly(STOP_1, STOP_2,
                    RIA.position());

            fleet.tick(NOW.plusSeconds(60), Duration.ofSeconds(50));
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().route()).as("past the first stop")
                    .containsExactly(STOP_2, RIA.position());

            Reading back = only(fleet.tick(NOW.plusSeconds(300), Duration.ofSeconds(240)).readings());
            assertThat(back.position()).isEqualTo(RIA.position());
            assertThat(back.locked()).as("waits for the platform to lock it").isFalse();
            assertThat(back.hubId()).isEqualTo("hub-ria");
            assertThat(back.speedKmh()).isZero();
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().mode()).isEqualTo(Mode.WAITING);
        }

        @Test
        void withNoRouteTheVehicleWaitsWhereItIs() {
            fleet.command("RT-TUK-01", "unlock", List.of(), null, NOW);

            Reading reading = only(fleet.tick(NOW.plusSeconds(10), Duration.ofSeconds(10)).readings());
            assertThat(reading.locked()).isFalse();
            assertThat(reading.position()).isEqualTo(RIA.position());
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().mode()).isEqualTo(Mode.WAITING);
        }

        /** A repeated message (MQTT QoS 1) must not send the vehicle back to the trip's first stop. */
        @Test
        void theSameTripsUnlockAgainChangesNothing() {
            fleet.command("RT-TUK-01", "unlock", List.of(STOP_1, STOP_2), null, NOW);
            fleet.tick(NOW.plusSeconds(60), Duration.ofSeconds(60));

            assertThat(fleet.command("RT-TUK-01", "unlock", List.of(STOP_1, STOP_2), null, NOW))
                    .isEqualTo(CommandResult.COMPLETED);
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().route()).containsExactly(STOP_2, RIA.position());
        }

        @Test
        void anUnlockWithNoRouteLeavesAnUnlockedVehicleAsItIs() {
            fleet.command("RT-TUK-01", "unlock", List.of(STOP_1), null, NOW);

            assertThat(fleet.command("RT-TUK-01", "unlock", List.of(), null, NOW)).isEqualTo(CommandResult.COMPLETED);
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().route()).containsExactly(STOP_1, RIA.position());
        }

        /** Its last trip ended at the hub and the lock has not come yet when the next trip starts: it rides that. */
        @Test
        void aWaitingVehicleRidesTheNextTripsRoute() {
            fleet.command("RT-TUK-01", "unlock", List.of(STOP_1), null, NOW);
            fleet.tick(NOW.plusSeconds(200), Duration.ofSeconds(200));
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().mode()).isEqualTo(Mode.WAITING);

            assertThat(fleet.command("RT-TUK-01", "unlock", List.of(STOP_2), null, NOW))
                    .isEqualTo(CommandResult.COMPLETED);
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().mode()).isEqualTo(Mode.RIDING);
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().route()).containsExactly(STOP_2, RIA.position());
        }

        /** Its last trip ended while it rode back to the hub; the next one, even on the same route, is ridden. */
        @Test
        void aVehicleGoingBackAfterItsTripRidesTheNextTrip() {
            fleet.command("RT-TUK-01", "unlock", List.of(STOP_1, STOP_2), null, NOW);
            fleet.tick(NOW.plusSeconds(20), Duration.ofSeconds(20));
            fleet.command("RT-TUK-01", "lock", List.of(), null, NOW);

            assertThat(fleet.command("RT-TUK-01", "unlock", List.of(STOP_1, STOP_2), null, NOW))
                    .isEqualTo(CommandResult.COMPLETED);
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().route()).containsExactly(STOP_1, STOP_2,
                    RIA.position());
        }

        @Test
        void aVehicleWithAFaultIsNotUnlocked() {
            fleet.apply(List.of(new FleetEntry("RT-MOL-01", "ELECTRIC", 90.0, null, RIA, "BATTERY_OVERHEAT")), NOW);

            assertThat(fleet.command("RT-MOL-01", "unlock", List.of(STOP_1), null, NOW))
                    .isEqualTo(CommandResult.rejected("VEHICLE_FAULT"));
            assertThat(fleet.vehicle("RT-MOL-01").orElseThrow().mode()).isEqualTo(Mode.PARKED);
        }
    }

    @Nested
    class Lock {

        @Test
        void aWaitingVehicleIsLockedWhereItIs() {
            fleet.command("RT-TUK-01", "unlock", List.of(), null, NOW);

            assertThat(fleet.command("RT-TUK-01", "lock", List.of(), null, NOW)).isEqualTo(CommandResult.COMPLETED);
            assertThat(only(fleet.tick(NOW, Duration.ZERO).readings()).locked()).isTrue();
        }

        @Test
        void aParkedVehicleStaysLocked() {
            assertThat(fleet.command("RT-TUK-01", "lock", List.of(), null, NOW)).isEqualTo(CommandResult.COMPLETED);
        }

        /** The trip ended while it rode: it leaves the rest of the route and goes straight back to its hub. */
        @Test
        void aRidingVehicleIsRefusedAndGoesBackToItsHub() {
            fleet.command("RT-TUK-01", "unlock", List.of(STOP_1, STOP_2), null, NOW);
            fleet.tick(NOW.plusSeconds(20), Duration.ofSeconds(20));

            assertThat(fleet.command("RT-TUK-01", "lock", List.of(), null, NOW))
                    .isEqualTo(CommandResult.rejected("NOT_AT_HUB"));
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().route()).containsExactly(RIA.position());

            Reading back = only(fleet.tick(NOW.plusSeconds(60), Duration.ofSeconds(40)).readings());
            assertThat(back.hubId()).isEqualTo("hub-ria");
            assertThat(back.locked()).as("the platform asked: it locks itself at the hub").isTrue();
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().mode()).isEqualTo(Mode.PARKED);
        }

        /** Out of energy on the way back, it locks itself where it stops: no hub reading would ever ask again. */
        @Test
        void aVehicleRefusedThatRunsOutOfEnergyLocksItselfWhereItStops() {
            fleet.apply(List.of(new FleetEntry("RT-MOL-04", "ELECTRIC", 0.5, null, RIA, null)), NOW);
            fleet.command("RT-MOL-04", "unlock", List.of(STOP_2), null, NOW);
            fleet.tick(NOW.plusSeconds(20), Duration.ofSeconds(20));
            assertThat(fleet.command("RT-MOL-04", "lock", List.of(), null, NOW))
                    .isEqualTo(CommandResult.rejected("NOT_AT_HUB"));

            fleet.tick(NOW.plusSeconds(35), Duration.ofSeconds(15));

            SimulatedVehicle vehicle = fleet.vehicle("RT-MOL-04").orElseThrow();
            assertThat(vehicle.battery()).isZero();
            assertThat(vehicle.mode()).isEqualTo(Mode.PARKED);
            assertThat(RIA.position().metresTo(vehicle.position())).as("short of the hub").isGreaterThan(25);
        }

        /** With no hub to go back to, it is locked where it is. */
        @Test
        void aRidingVehicleWithNoHubIsLockedWhereItIs() {
            fleet.apply(List.of(new FleetEntry("RT-MOL-03", "PETROL", 90.0, STOP_1, null, null)), NOW);
            fleet.command("RT-MOL-03", "unlock", List.of(STOP_2), null, NOW);

            assertThat(fleet.command("RT-MOL-03", "lock", List.of(), null, NOW)).isEqualTo(CommandResult.COMPLETED);
            assertThat(fleet.vehicle("RT-MOL-03").orElseThrow().mode()).isEqualTo(Mode.PARKED);
        }
    }

    @Nested
    class Commands {

        @Test
        void aCommandReceivedAfterItExpiresIsRejectedAndNotApplied() {
            assertThat(fleet.command("RT-TUK-01", "unlock", List.of(STOP_1), NOW.minusMillis(1), NOW))
                    .isEqualTo(CommandResult.rejected("EXPIRED"));
            assertThat(fleet.vehicle("RT-TUK-01").orElseThrow().mode()).isEqualTo(Mode.PARKED);
        }

        @Test
        void aCommandAtExactlyItsExpiryIsOnTime() {
            assertThat(fleet.command("RT-TUK-01", "unlock", List.of(STOP_1), NOW, NOW))
                    .isEqualTo(CommandResult.COMPLETED);
        }

        @ParameterizedTest
        @ValueSource(strings = {"lock", "unlock", "ping", "repair"})
        void aCommandToAnUnknownVehicleIsRejected(String command) {
            assertThat(fleet.command("NOPE", command, List.of(), null, NOW))
                    .isEqualTo(CommandResult.rejected("UNKNOWN_VEHICLE"));
        }

        @Test
        void aPingIsAnswered() {
            assertThat(fleet.command("RT-TUK-01", "ping", List.of(), null, NOW)).isEqualTo(CommandResult.COMPLETED);
        }

        @Test
        void anUnknownCommandIsNotAnswered() {
            assertThatThrownBy(() -> fleet.command("RT-TUK-01", "honk", List.of(), null, NOW))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void aRepairClearsTheFaultAndSaysSo() {
            fleet.apply(List.of(new FleetEntry("RT-MOL-01", "ELECTRIC", 90.0, null, RIA, "FLAT_TIRE")), NOW);

            assertThat(fleet.command("RT-MOL-01", "repair", List.of(), null, NOW)).isEqualTo(CommandResult.COMPLETED);

            Fleet.Tick tick = fleet.tick(NOW, Duration.ZERO);
            assertThat(tick.events()).containsExactly(new FaultEvent("RT-MOL-01", NOW, false, "FLAT_TIRE",
                    "WARNING"));
            assertThat(fleet.vehicle("RT-MOL-01").orElseThrow().fault()).isEmpty();
        }
    }

    @Nested
    class Energy {

        @Test
        void drainsWhileRiding() {
            fleet.command("RT-TUK-01", "unlock", List.of(STOP_2), null, NOW);

            assertThat(only(fleet.tick(NOW.plusSeconds(60), Duration.ofSeconds(60)).readings()).batteryPercent())
                    .isEqualTo(79.0);
        }

        @Test
        void stopsWhereItIsWithNoEnergyLeft() {
            fleet.apply(List.of(new FleetEntry("RT-MOL-04", "ELECTRIC", 0.5, null, RIA, null)), NOW);
            fleet.command("RT-MOL-04", "unlock", List.of(STOP_2), null, NOW);

            fleet.tick(NOW.plusSeconds(60), Duration.ofSeconds(60));

            SimulatedVehicle vehicle = fleet.vehicle("RT-MOL-04").orElseThrow();
            assertThat(vehicle.battery()).isZero();
            assertThat(vehicle.mode()).isEqualTo(Mode.WAITING);
        }

        @Test
        void anElectricVehicleChargesParkedAtItsHub() {
            assertThat(only(fleet.tick(NOW.plusSeconds(60), Duration.ofSeconds(60)).readings()).batteryPercent())
                    .isEqualTo(82.0);
        }

        @Test
        void aPetrolVehicleDoesNotCharge() {
            Fleet petrol = new Fleet(SETTINGS, new Random(1));
            petrol.apply(List.of(new FleetEntry("DK-KRT-01", "PETROL", 50.0, null, RIA, null)), NOW);

            assertThat(only(petrol.tick(NOW.plusSeconds(60), Duration.ofSeconds(60)).readings()).batteryPercent())
                    .isEqualTo(50.0);
        }
    }

    @Nested
    class Faults {

        @Test
        void aRandomFaultIsRaisedAndClearsAfterItsDuration() {
            Fleet faulty = new Fleet(new Settings(36, 1, 0, 1, Duration.ofMinutes(10), 25), new Random(1));
            faulty.apply(List.of(new FleetEntry("RT-TUK-01", "ELECTRIC", 80.0, null, RIA, null)), NOW);

            Fleet.Tick raised = faulty.tick(NOW, Duration.ZERO);
            FaultEvent event = raised.events().getFirst();
            assertThat(event.raised()).isTrue();
            assertThat(Fleet.FAULTS).containsEntry(event.code(), event.severity());
            assertThat(only(raised.readings()).faultCode()).isEqualTo(event.code());

            assertThat(faulty.tick(NOW.plusSeconds(599), Duration.ZERO).events()).as("still there").isEmpty();
            Fleet.Tick cleared = faulty.tick(NOW.plusSeconds(600), Duration.ZERO);
            assertThat(cleared.events()).containsExactly(new FaultEvent("RT-TUK-01", NOW.plusSeconds(600), false,
                    event.code(), event.severity()));
        }

        @Test
        void withNoFaultProbabilityNoFaultAppears() {
            assertThat(fleet.tick(NOW, Duration.ofHours(1)).events()).isEmpty();
        }
    }

    private static Reading only(List<Reading> readings) {
        assertThat(readings).hasSize(1);
        return readings.getFirst();
    }
}
