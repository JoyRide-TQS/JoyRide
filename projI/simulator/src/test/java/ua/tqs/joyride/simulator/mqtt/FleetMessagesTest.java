package ua.tqs.joyride.simulator.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.simulator.fleet.CommandResult;
import ua.tqs.joyride.simulator.fleet.FaultEvent;
import ua.tqs.joyride.simulator.fleet.FleetEntry;
import ua.tqs.joyride.simulator.fleet.GeoPoint;
import ua.tqs.joyride.simulator.fleet.Hub;
import ua.tqs.joyride.simulator.fleet.Reading;

/** SCRUM-432: JoyRide's fleet contract 1.2.0 (README.md), as the simulator writes and reads it. */
class FleetMessagesTest {

    private static final Instant AT = Instant.parse("2026-12-15T17:00:00Z");
    private static final UUID COMMAND_ID = UUID.fromString("e5b2a9c1-0d3f-4a8e-8b77-1c2d3e4f5a04");
    private static final String COMMAND_TOPIC = "fleet/joyride/vehicles/RT-TUK-01/commands/unlock";

    private final JsonMapper json = JsonMapper.builder().build();
    private final FleetMessages messages = new FleetMessages(json, "joyride");

    @Test
    void subscribesToEveryVehiclesCommandsAndToTheFleet() {
        assertThat(messages.subscriptions()).containsExactly("fleet/joyride/vehicles/+/commands/+",
                "fleet/joyride/simulator/fleet");
        assertThat(messages.helloTopic()).isEqualTo("fleet/joyride/simulator/hello");
        assertThat(messages.vehicleTopic("RT-TUK-01", "telemetry")).isEqualTo(
                "fleet/joyride/vehicles/RT-TUK-01/telemetry");
        assertThat(messages.isFleet("fleet/joyride/simulator/fleet")).isTrue();
        assertThat(messages.isFleet(COMMAND_TOPIC)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a/b", "x x"})
    void refusesAFleetIdThatIsNoIdentifier(String fleetId) {
        assertThatThrownBy(() -> new FleetMessages(json, fleetId)).isInstanceOf(IllegalArgumentException.class);
    }

    @Nested
    class Written {

        @Test
        void aReadingHasTheEnvelopeAndTheVehiclesState() {
            JsonNode reading = json.readTree(messages.reading(new Reading("RT-TUK-01", AT, 79.5, false,
                    new GeoPoint(40.6411, -8.6536), null, 15, "FLAT_TIRE")));

            assertThat(reading.get("schemaVersion").stringValue()).isEqualTo("1.2.0");
            assertThat(reading.get("type").stringValue()).isEqualTo("telemetry");
            assertThat(reading.get("timestamp").stringValue()).isEqualTo("2026-12-15T17:00:00Z");
            assertThat(reading.get("fleetId").stringValue()).isEqualTo("joyride");
            assertThat(reading.get("vehicleId").stringValue()).isEqualTo("RT-TUK-01");
            assertThat(UUID.fromString(reading.get("messageId").stringValue())).isNotNull();
            assertThat(reading.get("data").toString()).isEqualTo("{\"batteryPercent\":79.5,\"lockState\":\"unlocked\","
                    + "\"position\":{\"lat\":40.6411,\"lon\":-8.6536},\"hubId\":null,\"speedKmh\":15.0,"
                    + "\"faultCode\":\"FLAT_TIRE\"}");
        }

        @Test
        void aLockedReadingAtAHub() {
            JsonNode data = json.readTree(messages.reading(new Reading("RT-TUK-01", AT, 80, true,
                    new GeoPoint(40.6411, -8.6536), "hub-ria", 0, null))).get("data");

            assertThat(data.get("lockState").stringValue()).isEqualTo("locked");
            assertThat(data.get("hubId").stringValue()).isEqualTo("hub-ria");
            assertThat(data.get("faultCode").isNull()).isTrue();
        }

        @Test
        void aFaultEventSaysWhetherItWasRaisedOrCleared() {
            JsonNode raised = json.readTree(messages.event(new FaultEvent("RT-TUK-01", AT, true, "FLAT_TIRE",
                    "WARNING")));
            JsonNode cleared = json.readTree(messages.event(new FaultEvent("RT-TUK-01", AT, false, "FLAT_TIRE",
                    "WARNING")));

            assertThat(raised.get("type").stringValue()).isEqualTo("event");
            assertThat(raised.get("data").toString()).isEqualTo("{\"eventType\":\"FAULT_RAISED\","
                    + "\"faultCode\":\"FLAT_TIRE\",\"severity\":\"WARNING\",\"lockState\":null}");
            assertThat(cleared.get("data").get("eventType").stringValue()).isEqualTo("FAULT_CLEARED");
        }

        @Test
        void aResponseEchoesTheCommandWithItsStatusAndReason() {
            Command command = new Command("RT-TUK-01", "lock", COMMAND_ID, null, List.of());

            JsonNode rejected = json.readTree(messages.response(command, CommandResult.rejected("NOT_AT_HUB"), AT));
            JsonNode completed = json.readTree(messages.response(command, CommandResult.COMPLETED, AT));

            assertThat(rejected.get("type").stringValue()).isEqualTo("response");
            assertThat(rejected.get("data").toString()).isEqualTo("{\"commandId\":\"" + COMMAND_ID + "\","
                    + "\"command\":\"lock\",\"status\":\"REJECTED\",\"reason\":\"NOT_AT_HUB\"}");
            assertThat(completed.get("data").get("reason").isNull()).isTrue();
        }

        @Test
        void aHelloHasTheEnvelopeAndNoVehicle() {
            JsonNode hello = json.readTree(messages.hello(AT));

            assertThat(hello.get("type").stringValue()).isEqualTo("hello");
            assertThat(hello.get("fleetId").stringValue()).isEqualTo("joyride");
            assertThat(hello.has("vehicleId")).isFalse();
            assertThat(hello.get("data").isEmpty()).isTrue();
        }
    }

    @Nested
    class Commands {

        @Test
        void anUnlockHasItsCommandIdExpiryAndRoute() {
            Command command = messages.command(COMMAND_TOPIC, command("RT-TUK-01", "{\"commandId\": \"" + COMMAND_ID
                    + "\", \"expiresAt\": \"2026-12-15T17:00:30Z\", \"route\": [{\"lat\": 40.6411, \"lon\": -8.6536},"
                    + " {\"lat\": 40.6125, \"lon\": -8.7492}]}"));

            assertThat(command).isEqualTo(new Command("RT-TUK-01", "unlock", COMMAND_ID,
                    Instant.parse("2026-12-15T17:00:30Z"),
                    List.of(new GeoPoint(40.6411, -8.6536), new GeoPoint(40.6125, -8.7492))));
        }

        @Test
        void aCommandWithNoExpiryOrRoute() {
            Command command = messages.command("fleet/joyride/vehicles/RT-TUK-01/commands/lock",
                    command("RT-TUK-01", "{\"commandId\": \"" + COMMAND_ID + "\", \"route\": null}"));

            assertThat(command.expiresAt()).isNull();
            assertThat(command.route()).isEmpty();
            assertThat(command.name()).isEqualTo("lock");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "another vehicle   | RT-TUK-02 | {\"commandId\": \"e5b2a9c1-0d3f-4a8e-8b77-1c2d3e4f5a04\"}",
            "no commandId      | RT-TUK-01 | {}",
            "commandId no UUID | RT-TUK-01 | {\"commandId\": \"42\"}",
            "expiry not UTC    | RT-TUK-01 | {\"commandId\": \"e5b2a9c1-0d3f-4a8e-8b77-1c2d3e4f5a04\", \"expiresAt\": \"soon\"}",
            "expiry no text    | RT-TUK-01 | {\"commandId\": \"e5b2a9c1-0d3f-4a8e-8b77-1c2d3e4f5a04\", \"expiresAt\": 5}",
            "route no list     | RT-TUK-01 | {\"commandId\": \"e5b2a9c1-0d3f-4a8e-8b77-1c2d3e4f5a04\", \"route\": {}}",
            "point no number   | RT-TUK-01 | {\"commandId\": \"e5b2a9c1-0d3f-4a8e-8b77-1c2d3e4f5a04\", \"route\": [{\"lat\": \"x\", \"lon\": 1}]}",
            "point out of range| RT-TUK-01 | {\"commandId\": \"e5b2a9c1-0d3f-4a8e-8b77-1c2d3e4f5a04\", \"route\": [{\"lat\": 91, \"lon\": 1}]}",
        })
        void aCommandThatBreaksTheContractIsRefused(String why, String vehicleId, String data) {
            assertThatThrownBy(() -> messages.command(COMMAND_TOPIC, command(vehicleId, data)))
                    .isInstanceOf(InvalidMessageException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"fleet/other/vehicles/RT-TUK-01/commands/lock", "fleet/joyride/vehicles/RT-TUK-01/lock",
            "fleet/joyride/hubs/RT-TUK-01/commands/lock"})
        void aCommandOnAnotherTopicIsRefused(String topic) {
            assertThatThrownBy(() -> messages.command(topic, command("RT-TUK-01", "{\"commandId\": \"" + COMMAND_ID
                    + "\"}"))).isInstanceOf(InvalidMessageException.class);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "not JSON        | nope",
            "not an object   | [1]",
            "another version | {\"schemaVersion\": \"2.0.0\", \"type\": \"command\", \"fleetId\": \"joyride\"}",
            "another type    | {\"schemaVersion\": \"1.0.0\", \"type\": \"event\", \"fleetId\": \"joyride\"}",
            "another fleet   | {\"schemaVersion\": \"1.0.0\", \"type\": \"command\", \"fleetId\": \"other\"}",
            "no data         | {\"schemaVersion\": \"1.0.0\", \"type\": \"command\", \"fleetId\": \"joyride\", \"vehicleId\": \"RT-TUK-01\"}",
        })
        void aMessageWhoseEnvelopeBreaksTheContractIsRefused(String why, String payload) {
            assertThatThrownBy(() -> messages.command(COMMAND_TOPIC, payload.getBytes(StandardCharsets.UTF_8)))
                    .isInstanceOf(InvalidMessageException.class);
        }
    }

    @Nested
    class TheFleet {

        @Test
        void eachVehicleHasItsLastStateAndHub() {
            List<FleetEntry> fleet = messages.fleet(fleet("[{\"vehicleId\": \"RT-MOL-01\", \"energyType\": \"ELECTRIC\","
                    + " \"batteryPercent\": 84.5, \"position\": {\"lat\": 40.6143, \"lon\": -8.7514},"
                    + " \"hub\": {\"id\": \"hub-1\", \"lat\": 40.6411, \"lon\": -8.6536}, \"faultCode\": \"FLAT_TIRE\"},"
                    + " {\"vehicleId\": \"RT-MOL-6\", \"energyType\": null, \"batteryPercent\": null, \"position\": null,"
                    + " \"hub\": null, \"faultCode\": null}]"));

            Hub hub = new Hub("hub-1", new GeoPoint(40.6411, -8.6536));
            assertThat(fleet).containsExactly(
                    new FleetEntry("RT-MOL-01", "ELECTRIC", 84.5, new GeoPoint(40.6143, -8.7514), hub, "FLAT_TIRE"),
                    new FleetEntry("RT-MOL-6", null, null, null, null, null));
        }

        /** 1.2.0: a vehicle on a trip comes with its trip's stops. */
        @Test
        void aVehicleOnATripComesWithItsRoute() {
            List<FleetEntry> fleet = messages.fleet(fleet("[{\"vehicleId\": \"RT-MOL-01\","
                    + " \"route\": [{\"lat\": 40.6411, \"lon\": -8.6536}, {\"lat\": 40.6125, \"lon\": -8.7492}]}]"));

            assertThat(fleet).extracting(FleetEntry::route).containsExactly(
                    List.of(new GeoPoint(40.6411, -8.6536), new GeoPoint(40.6125, -8.7492)));
        }

        @Test
        void aVehicleThatBreaksTheContractIsLeftOut() {
            List<FleetEntry> fleet = messages.fleet(fleet("[{\"vehicleId\": \"RT MOL\"},"
                    + " {\"vehicleId\": \"RT-MOL-02\", \"batteryPercent\": 101},"
                    + " {\"vehicleId\": \"RT-MOL-03\", \"hub\": {\"id\": \"a/b\", \"lat\": 0, \"lon\": 0}},"
                    + " {\"vehicleId\": \"RT-MOL-05\", \"route\": {\"lat\": 0, \"lon\": 0}},"
                    + " {\"vehicleId\": \"RT-MOL-04\"}]"));

            assertThat(fleet).extracting(FleetEntry::vehicleId).containsExactly("RT-MOL-04");
        }

        @Test
        void aFleetWithoutVehiclesIsRefused() {
            assertThatThrownBy(() -> messages.fleet(("{\"schemaVersion\": \"1.1.0\", \"type\": \"fleet\","
                    + " \"fleetId\": \"joyride\", \"data\": {}}").getBytes(StandardCharsets.UTF_8)))
                    .isInstanceOf(InvalidMessageException.class);
        }

        private static byte[] fleet(String vehicles) {
            return ("{\"schemaVersion\": \"1.1.0\", \"messageId\": \"" + UUID.randomUUID() + "\", \"type\": \"fleet\","
                    + " \"timestamp\": \"2026-12-15T17:00:00Z\", \"fleetId\": \"joyride\", \"data\": {\"vehicles\": "
                    + vehicles + "}}").getBytes(StandardCharsets.UTF_8);
        }
    }

    private static byte[] command(String vehicleId, String data) {
        return ("{\"schemaVersion\": \"1.1.0\", \"messageId\": \"" + UUID.randomUUID() + "\", \"type\": \"command\","
                + " \"timestamp\": \"2026-12-15T17:00:00Z\", \"fleetId\": \"joyride\", \"vehicleId\": \"" + vehicleId
                + "\", \"data\": " + data + "}").getBytes(StandardCharsets.UTF_8);
    }
}
