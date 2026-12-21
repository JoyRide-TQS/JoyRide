package ua.tqs.joyride.simulator.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SettingsTest {

    @Test
    void fifteenKilometresAnHourIsAbout4MetresASecond() {
        Settings settings = new Settings(15, 1, 0, 0, Duration.ofMinutes(10), 25);

        assertThat(settings.rideSpeedMetresPerSecond()).isEqualTo(15 / 3.6);
    }

    @ParameterizedTest(name = "speed {0}, drain {1}, charge {2}, faults {3}, radius {4}")
    @CsvSource({
        "0,  1,  0,  0,   25",
        "15, -1, 0,  0,   25",
        "15, 1,  -1, 0,   25",
        "15, 1,  0,  -0.1, 25",
        "15, 1,  0,  1.1, 25",
        "15, 1,  0,  0,   -1",
    })
    void refusesASettingOutOfRange(double speed, double drain, double charge, double faults, double radius) {
        assertThatThrownBy(() -> new Settings(speed, drain, charge, faults, Duration.ofMinutes(10), radius))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesAFaultThatNeverLasts() {
        assertThatThrownBy(() -> new Settings(15, 1, 0, 0, Duration.ZERO, 25))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Settings(15, 1, 0, 0, null, 25)).isInstanceOf(IllegalArgumentException.class);
    }
}
