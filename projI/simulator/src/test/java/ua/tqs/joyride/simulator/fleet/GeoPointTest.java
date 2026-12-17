package ua.tqs.joyride.simulator.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class GeoPointTest {

    private static final GeoPoint HUB_RIA = new GeoPoint(40.6411, -8.6536);
    private static final GeoPoint COSTA_NOVA = new GeoPoint(40.6125, -8.7492);

    /** About 8.7 km between Aveiro's centre and Costa Nova, along the Earth's surface. */
    @Test
    void measuresTheDistanceInMetres() {
        assertThat(HUB_RIA.metresTo(COSTA_NOVA)).isCloseTo(8_672, within(5.0));
        assertThat(HUB_RIA.metresTo(HUB_RIA)).isZero();
    }

    @Test
    void movesTheGivenMetresTowardsATarget() {
        GeoPoint moved = HUB_RIA.towards(COSTA_NOVA, 1_000);

        assertThat(HUB_RIA.metresTo(moved)).isCloseTo(1_000, within(5.0));
        assertThat(moved.metresTo(COSTA_NOVA)).isCloseTo(7_672, within(5.0));
    }

    @Test
    void stopsAtTheTargetWhenItIsCloser() {
        assertThat(HUB_RIA.towards(COSTA_NOVA, 50_000)).isEqualTo(COSTA_NOVA);
        assertThat(HUB_RIA.towards(HUB_RIA, 10)).isEqualTo(HUB_RIA);
    }

    @ParameterizedTest(name = "{0}, {1}")
    @CsvSource({"90.1, 0", "-90.1, 0", "0, 180.1", "0, -180.1", "NaN, 0"})
    void refusesAPositionOutOfRange(double lat, double lon) {
        assertThatThrownBy(() -> new GeoPoint(lat, lon)).isInstanceOf(IllegalArgumentException.class);
    }
}
