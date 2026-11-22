package ua.tqs.joyride.unit.tourist;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import ua.tqs.joyride.entity.operator.VehicleCategory;

/** BR33: one person cannot book every seat of a trip; each vehicle type has its own limit. */
class SeatLimitPerPersonTest {

    @ParameterizedTest
    @CsvSource({
        "TUKTUK,        4",
        "MOLICEIRO,     10",
        "TOURIST_TRAIN, 10",
        "KART,          8",
    })
    void eachVehicleTypeHasItsLimitOfSeatsPerPerson(VehicleCategory vehicleType, int limit) {
        assertThat(vehicleType.maxSeatsPerPerson()).isEqualTo(limit);
    }
}
