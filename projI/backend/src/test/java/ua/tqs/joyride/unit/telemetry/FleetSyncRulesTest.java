package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.tqs.joyride.unit.support.TestEntities.vehicle;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.service.telemetry.FleetSyncRules;

/** SCRUM-432: which vehicles the fleet simulator simulates. */
class FleetSyncRulesTest {

    @ParameterizedTest
    @ValueSource(strings = {"RT-MOL-01", "dk_krt_1", "A"})
    void aCodeOfLettersDigitsDashesAndUnderscoresIsASimulatorId(String code) {
        assertThat(FleetSyncRules.isSimulatorId(code)).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"RT MOL 01", "RT/MOL", "RT+MOL"})
    void anyOtherCodeIsNot(String code) {
        assertThat(FleetSyncRules.isSimulatorId(code)).isFalse();
    }

    /** 64 characters fit; 65 do not. */
    @Test
    void aSimulatorIdHasAtMost64Characters() {
        assertThat(FleetSyncRules.isSimulatorId("A".repeat(64))).isTrue();
        assertThat(FleetSyncRules.isSimulatorId("A".repeat(65))).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = VehicleState.class, names = "RETIRED", mode = EnumSource.Mode.EXCLUDE)
    void aVehicleInTheFleetIsSimulated(VehicleState state) {
        assertThat(FleetSyncRules.isSimulated(vehicle("RT-MOL-01", state))).isTrue();
    }

    @Test
    void aRetiredVehicleHasLeftTheFleet() {
        assertThat(FleetSyncRules.isSimulated(vehicle("RT-MOL-01", VehicleState.RETIRED))).isFalse();
    }

    @Test
    void aVehicleWhoseCodeIsNoSimulatorIdIsNot() {
        assertThat(FleetSyncRules.isSimulated(vehicle("RT MOL 01", VehicleState.AVAILABLE))).isFalse();
    }
}
