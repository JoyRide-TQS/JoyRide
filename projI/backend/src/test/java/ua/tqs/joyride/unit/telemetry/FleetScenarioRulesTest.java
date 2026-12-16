package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.tqs.joyride.unit.support.TestEntities.vehicle;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.service.telemetry.FleetScenarioRules;

/**
 * SCRUM-429: a vehicle added on the platform reaches the simulator in a new scenario, given only while the whole fleet
 * is parked and locked, so the simulator's restart takes no vehicle off a trip.
 */
class FleetScenarioRulesTest {

    @ParameterizedTest(name = "\"{0}\" is a simulator id")
    @ValueSource(strings = {"RT-MOL-6", "kart_01", "A",
        "a234567890123456789012345678901234567890123456789012345678901234"})
    void codesOfLettersDigitsHyphensAndUnderscoresUpTo64CanBeInTheScenario(String code) {
        assertThat(FleetScenarioRules.isSimulatorId(code)).isTrue();
    }

    @ParameterizedTest(name = "\"{0}\" is not a simulator id")
    @NullAndEmptySource
    @ValueSource(strings = {"RT MOL 6", "RT.MOL", "TUK/01", "Barco-Ç",
        "a2345678901234567890123456789012345678901234567890123456789012345"})
    void otherCodesCannotBeInTheScenario(String code) {
        assertThat(FleetScenarioRules.isSimulatorId(code)).isFalse();
    }

    @Test
    void theMissingCodesAreThoseTheScenarioLacks() {
        assertThat(FleetScenarioRules.missing(Set.of("RT-MOL-01", "DK-KRT-01"),
                List.of("RT-MOL-01", "DK-KRT-01", "RT-MOL-6", "CN-BUS-02")))
                .containsExactly("CN-BUS-02", "RT-MOL-6");
    }

    /** MQTT topics are case-sensitive: a scenario id that differs only in case would not get the vehicle's commands. */
    @Test
    void aCodeTheScenarioHasInAnotherCaseIsMissing() {
        assertThat(FleetScenarioRules.missing(Set.of("RT-MOL-01", "dk-krt-01"), List.of("RT-MOL-01", "DK-KRT-01")))
                .containsExactly("DK-KRT-01");
    }

    @Test
    void noCodeIsMissingWhenTheScenarioHasThemAll() {
        assertThat(FleetScenarioRules.missing(Set.of("RT-MOL-01", "RT-MOL-6"), List.of("RT-MOL-6"))).isEmpty();
    }

    /** Decision table: a vehicle on a trip in progress, or unlocked, holds the restart back; anything else does not. */
    @ParameterizedTest(name = "{0}, locked {1} -> restart {2}")
    @CsvSource(nullValues = "null", value = {
        "AVAILABLE, true, true",
        "RESERVED, true, true",
        "UNDER_MAINTENANCE, true, true",
        "AVAILABLE, null, true",
        "IN_USE, true, false",
        "IN_USE, false, false",
        "AVAILABLE, false, false"})
    void theSimulatorRestartsOnlyWithNoVehicleOnATripOrUnlocked(VehicleState state, Boolean locked,
            boolean canRestart) {
        Vehicle parked = vehicle("RT-MOL-01", VehicleState.AVAILABLE);
        parked.setLocked(true);
        Vehicle other = vehicle("RT-MOL-02", state);
        other.setLocked(locked);

        assertThat(FleetScenarioRules.canRestart(List.of(parked, other))).isEqualTo(canRestart);
    }

    @Test
    void aVehicleWithNoStateDoesNotHoldTheRestartBack() {
        Vehicle vehicle = vehicle("RT-MOL-6", VehicleState.AVAILABLE);
        vehicle.setStatus(null);

        assertThat(FleetScenarioRules.canRestart(List.of(vehicle))).isTrue();
    }
}
