package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import ua.tqs.joyride.adapter.telemetry.SimulatorScenarioFile;
import ua.tqs.joyride.service.telemetry.ScenarioVehicle;
import ua.tqs.joyride.service.telemetry.ScenarioVehicle.ScenarioHub;

/**
 * SCRUM-429: the scenario the backend gives the fleet simulator is the committed one with each of JoyRide's vehicles at
 * its last known state, so restarting the simulator on it changes nothing but the vehicles added.
 */
class SimulatorScenarioFileTest {

    private static final String BASE = """
            # The committed scenario
            fleetId: joyride
            simulation:
              emissionIntervalSeconds: 10
              seed: 2026
              faultProbability: 0
              drainPercentPerMinute: 1
            hubs:
              - id: hub-ria
                name: Hub Ria
                position: { lat: 40.6411, lon: -8.6536 }
              - id: hub-costa-nova
                name: Hub Costa Nova
                position: { lat: 40.6143, lon: -8.7514 }
            vehicles:
              - { id: RT-MOL-01, type: E_SCOOTER, hub: hub-ria, battery: 85 }
              - { id: DK-KRT-01, type: E_SCOOTER, hub: hub-costa-nova, battery: 19 }
              - { id: KEEP-01, type: E_SCOOTER, hub: hub-ria, battery: 50 }
            faults:
              - { vehicle: RT-MOL-01, code: FLAT_TIRE, atSeconds: 60, clearAfterSeconds: 300 }
              - { vehicle: DK-KRT-01, code: BRAKE_WEAR, atSeconds: 120 }
              - { vehicle: KEEP-01, code: BATTERY_OVERHEAT, atSeconds: 10 }
            """;
    private static final Instant NOW = Instant.parse("2026-12-15T10:01:40Z");
    /** Files written long before the test runs, whatever the date, so the one the test writes is the newer. */
    private static final FileTime LONG_AGO = FileTime.from(Instant.parse("2000-01-01T00:00:00Z"));
    private static final String AVEIRO_NORTE_ID = "6f7158cb-08e5-4391-a3e7-f3a442ccea9a";

    @TempDir
    private Path folder;
    private Path base;
    private Path generated;
    private SimulatorScenarioFile scenario;

    @BeforeEach
    void setUp() throws IOException {
        base = Files.writeString(folder.resolve("scenario.yml"), BASE);
        Files.setLastModifiedTime(base, LONG_AGO);
        generated = folder.resolve("generated.yml");
        scenario = new SimulatorScenarioFile(base, generated, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Nested
    class TheVehiclesTheSimulatorHas {

        @Test
        void areTheCommittedScenariosWhileNoneIsGenerated() {
            assertThat(scenario.vehicleCodes()).containsExactly("RT-MOL-01", "DK-KRT-01", "KEEP-01");
        }

        @Test
        void areTheGeneratedScenariosWhileItIsTheNewer() throws IOException {
            scenario.publish(List.of(newVehicle("RT-MOL-6", ria())));

            assertThat(scenario.vehicleCodes()).containsExactly("RT-MOL-01", "DK-KRT-01", "KEEP-01", "RT-MOL-6");
        }

        /** The simulator's start script runs the committed one again once it is edited, and so must the backend. */
        @Test
        void areTheCommittedScenariosAgainOnceItIsEditedAfterTheGeneratedOne() throws IOException {
            scenario.publish(List.of(newVehicle("RT-MOL-6", ria())));
            Files.setLastModifiedTime(generated, LONG_AGO);
            Files.setLastModifiedTime(base, FileTime.from(LONG_AGO.toInstant().plusSeconds(60)));

            assertThat(scenario.vehicleCodes()).containsExactly("RT-MOL-01", "DK-KRT-01", "KEEP-01");
        }

        @Test
        void cannotBeReadFromAScenarioThatIsNotAnObject() throws IOException {
            Files.writeString(base, "- just a list");

            assertThatThrownBy(scenario::vehicleCodes).isInstanceOf(IllegalStateException.class);
        }
    }

    @Nested
    class TheGeneratedScenario {

        private Map<String, Object> written;

        @BeforeEach
        void publish() throws IOException {
            ScenarioVehicle moved = new ScenarioVehicle("RT-MOL-01", new BigDecimal("42.50"),
                    new BigDecimal("40.614300"), new BigDecimal("-8.751400"), ria(), "FLAT_TIRE",
                    NOW.minusSeconds(100));
            ScenarioVehicle kart = new ScenarioVehicle("dk-krt-01", new BigDecimal("19.00"),
                    new BigDecimal("40.614300"), new BigDecimal("-8.751400"), null, null, null);
            ScenarioVehicle sameCodeAgain = new ScenarioVehicle("rt-mol-01", new BigDecimal("1.00"), null, null,
                    ria(), null, null);
            ScenarioVehicle atANewHub = new ScenarioVehicle("AV-NEW-1", null, null, null,
                    new ScenarioHub(AVEIRO_NORTE_ID, "Hub Aveiro Norte", new BigDecimal("40.700000"),
                            new BigDecimal("-8.600000")),
                    "UNKNOWN_FAULT", NOW.minusSeconds(5));
            ScenarioVehicle onlyAPosition = new ScenarioVehicle("XX-POS-1", new BigDecimal("150.00"),
                    new BigDecimal("40.500000"), new BigDecimal("-8.500000"), null, "BRAKE_WEAR",
                    NOW.minusSeconds(30));

            scenario.publish(List.of(moved, kart, sameCodeAgain, newVehicle("RT-MOL-6", ria()), atANewHub,
                    onlyAPosition));

            written = load(generated);
        }

        @Test
        void keepsTheCommittedFleetAndSimulationSettings() {
            assertThat(written).containsEntry("fleetId", "joyride").containsEntry("simulation",
                    Map.of("emissionIntervalSeconds", 10, "seed", 2026, "faultProbability", 0,
                            "drainPercentPerMinute", 1));
        }

        @Test
        void startsEachVehicleAtTheHubOfItsLastPositionWithItsLastEnergyLevel() {
            assertThat(vehicle("RT-MOL-01")).as("moved to Costa Nova by a trip")
                    .isEqualTo(Map.of("id", "RT-MOL-01", "type", "E_SCOOTER", "hub", "hub-costa-nova",
                            "battery", 42.5));
            assertThat(vehicle("dk-krt-01")).as("its code as JoyRide has it")
                    .isEqualTo(Map.of("id", "dk-krt-01", "type", "E_SCOOTER", "hub", "hub-costa-nova",
                            "battery", 19));
        }

        @Test
        void startsAVehicleNeverSeenAtItsHubFullyCharged() {
            assertThat(vehicle("RT-MOL-6"))
                    .isEqualTo(Map.of("id", "RT-MOL-6", "type", "E_BIKE", "hub", "hub-ria", "battery", 100));
        }

        @Test
        void addsTheHubOfAVehicleWhoseHubItLacks() {
            assertThat(hubs()).contains(Map.of("id", "hub-" + AVEIRO_NORTE_ID, "name", "Hub Aveiro Norte",
                    "position", Map.of("lat", 40.7, "lon", -8.6)));
            assertThat(vehicle("AV-NEW-1")).containsEntry("hub", "hub-" + AVEIRO_NORTE_ID);
        }

        @Test
        void addsAHubAtTheLastPositionOfAVehicleWithNoHub() {
            assertThat(hubs()).contains(Map.of("id", "at-XX-POS-1", "name", "Last position of XX-POS-1",
                    "position", Map.of("lat", 40.5, "lon", -8.5)));
            assertThat(vehicle("XX-POS-1")).as("a level above 100 % is read as 100 %")
                    .containsEntry("hub", "at-XX-POS-1").containsEntry("battery", 100);
        }

        @Test
        void keepsTheVehiclesJoyRideDoesNotHaveAndEachCodeOnce() {
            assertThat(list("vehicles")).extracting(vehicle -> vehicle.get("id"))
                    .containsExactly("RT-MOL-01", "dk-krt-01", "KEEP-01", "RT-MOL-6", "AV-NEW-1", "XX-POS-1");
        }

        @Test
        void raisesEachCurrentFaultAgainUntilTheTimeLeftToClearIt() {
            assertThat(list("faults")).containsExactly(
                    Map.of("vehicle", "KEEP-01", "code", "BATTERY_OVERHEAT", "atSeconds", 10),
                    Map.of("vehicle", "RT-MOL-01", "code", "FLAT_TIRE", "atSeconds", 0, "clearAfterSeconds", 200),
                    Map.of("vehicle", "XX-POS-1", "code", "BRAKE_WEAR", "atSeconds", 0));
        }

        @Test
        void saysItIsGenerated() throws IOException {
            assertThat(Files.readString(generated)).startsWith("# Generated by the JoyRide backend");
        }

        private Map<String, Object> vehicle(String id) {
            return list("vehicles").stream().filter(vehicle -> id.equals(vehicle.get("id"))).findFirst()
                    .orElseThrow();
        }

        private List<Map<String, Object>> hubs() {
            return list("hubs");
        }

        @SuppressWarnings("unchecked")
        private List<Map<String, Object>> list(String key) {
            return (List<Map<String, Object>>) written.get(key);
        }
    }

    @Test
    void aFaultWhoseTimeToClearIsUpClearsAtOnce() throws IOException {
        scenario.publish(List.of(new ScenarioVehicle("RT-MOL-01", null, null, null, ria(), "FLAT_TIRE",
                NOW.minusSeconds(900))));

        assertThat(load(generated).get("faults")).asInstanceOf(LIST).contains(
                Map.of("vehicle", "RT-MOL-01", "code", "FLAT_TIRE", "atSeconds", 0, "clearAfterSeconds", 1));
    }

    private static ScenarioHub ria() {
        return new ScenarioHub("d0000000-0000-4000-8000-00000000a001", "Hub Ria", new BigDecimal("40.641150"),
                new BigDecimal("-8.653650"));
    }

    private static ScenarioVehicle newVehicle(String code, ScenarioHub hub) {
        return new ScenarioVehicle(code, null, null, null, hub, null, null);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> load(Path file) throws IOException {
        return (Map<String, Object>) new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(file));
    }
}
