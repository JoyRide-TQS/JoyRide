package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.adapter.telemetry.CommandReply;
import ua.tqs.joyride.adapter.telemetry.InvalidTelemetryMessageException;
import ua.tqs.joyride.adapter.telemetry.SimulatorMessages;
import ua.tqs.joyride.entity.operator.FaultSeverity;
import ua.tqs.joyride.service.telemetry.FaultChange;
import ua.tqs.joyride.service.telemetry.RoutePoint;
import ua.tqs.joyride.service.telemetry.SimulatedVehicle;
import ua.tqs.joyride.service.telemetry.SimulatedVehicle.SimulatedHub;
import ua.tqs.joyride.service.telemetry.VehicleCommand;
import ua.tqs.joyride.service.telemetry.VehicleFaultEvent;
import ua.tqs.joyride.service.telemetry.VehicleReading;

/**
 * The fleet simulator's messages, contract 1.0.0 (SCRUM-264): what the adapter reads, and what it refuses; and the
 * commands it writes and the replies it reads (SCRUM-429), and the fleet and hello of JoyRide's own simulator
 * (SCRUM-432). The examples follow the contract (projI/simulator/README.md).
 */
class SimulatorMessagesTest {

    private static final String TELEMETRY_TOPIC = "fleet/joyride/vehicles/RT-TUK-01/telemetry";
    private static final String EVENTS_TOPIC = "fleet/joyride/vehicles/RT-TUK-01/events";
    private static final String RESPONSES_TOPIC = "fleet/joyride/vehicles/RT-TUK-01/responses";

    private final SimulatorMessages messages = new SimulatorMessages(JsonMapper.builder().build(), "joyride");

    @Test
    void subscribesToEveryVehiclesTelemetryEventsAndRepliesOfItsFleetAndToItsSimulator() {
        assertThat(messages.subscriptions()).containsExactly("fleet/joyride/vehicles/+/telemetry",
                "fleet/joyride/vehicles/+/events", "fleet/joyride/vehicles/+/responses",
                "fleet/joyride/simulator/hello");
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({
        "fleet/joyride/vehicles/RT-TUK-01/telemetry, telemetry",
        "fleet/joyride/vehicles/RT-TUK-01/events,    events",
        "fleet/joyride/vehicles/RT-TUK-01/responses, responses",
        "fleet/joyride/simulator/hello,              hello",
        "fleet/other/simulator/hello,                ''",
        "fleet/joyride/simulator/fleet,              ''",
        "fleet/joyride/vehicles/RT-TUK-01/commands,  ''",
        "fleet/other/vehicles/RT-TUK-01/telemetry,   ''",
        "fleet/joyride/hubs/RT-TUK-01/telemetry,     ''",
        "fleet/joyride/vehicles/telemetry,           ''",
        "fleets/joyride/vehicles/RT-TUK-01/events,   ''",
    })
    void knowsTheKindOfMessageOfATopic(String topic, String kind) {
        assertThat(messages.kindOf(topic)).isEqualTo(kind.isEmpty() ? Optional.empty() : Optional.of(kind));
    }

    @Nested
    class Telemetry {

        @Test
        void aReadingHasTheVehiclesEnergyLockPositionAndFault() {
            VehicleReading reading = messages.reading(TELEMETRY_TOPIC, telemetry("""
                    "batteryPercent": 78.5, "lockState": "locked", "position": {"lat": 40.6405, "lon": -8.6538},
                    "hubId": "hub-03", "faultCode": "FLAT_TIRE", "speedKmh": 0, "aFieldOfALaterVersion": true"""));

            assertThat(reading).isEqualTo(new VehicleReading("RT-TUK-01", Instant.parse("2026-11-10T10:00:00Z"),
                    new BigDecimal("78.5"), true, new BigDecimal("40.6405"), new BigDecimal("-8.6538"),
                    "FLAT_TIRE", true));
        }

        /** SCRUM-429: riding between hubs, the vehicle has no hub; a message without the field is read the same. */
        @ParameterizedTest(name = "hub \"{0}\"")
        @ValueSource(strings = {"\"hubId\": null, ", ""})
        void aReadingWithoutHubIsNotAtAHub(String hub) {
            VehicleReading reading = messages.reading(TELEMETRY_TOPIC, telemetry("\"batteryPercent\": 64.5, "
                    + "\"lockState\": \"unlocked\", \"position\": {\"lat\": 40.63, \"lon\": -8.70}, " + hub
                    + "\"faultCode\": null"));

            assertThat(reading.atHub()).isFalse();
        }

        @Test
        void aHubThatIsNotAnIdentifierIsRefused() {
            byte[] payload = telemetry("\"batteryPercent\": 80, \"lockState\": \"locked\", \"position\": null, "
                    + "\"hubId\": \"hub/01\", \"faultCode\": null");

            assertThatThrownBy(() -> messages.reading(TELEMETRY_TOPIC, payload))
                    .isInstanceOf(InvalidTelemetryMessageException.class);
        }

        @Test
        void aReadingAtAHubWithoutPositionAndFaultHasNeither() {
            VehicleReading reading = messages.reading(TELEMETRY_TOPIC, telemetry("""
                    "batteryPercent": 20, "lockState": "unlocked", "position": null, "hubId": "hub-03",
                    "faultCode": null"""));

            assertThat(reading.hasPosition()).isFalse();
            assertThat(reading.locked()).isFalse();
            assertThat(reading.faultCode()).isNull();
        }

        @ParameterizedTest(name = "battery {0}% accepted")
        @ValueSource(strings = {"0", "100"})
        void theBatteryGoesFrom0To100(String battery) {
            VehicleReading reading = messages.reading(TELEMETRY_TOPIC, telemetry(
                    "\"batteryPercent\": " + battery + ", \"lockState\": \"locked\", \"position\": null, "
                            + "\"hubId\": \"hub-01\", \"faultCode\": null"));

            assertThat(reading.energyLevel()).isEqualByComparingTo(battery);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
            "\"batteryPercent\": -0.01, \"lockState\": \"locked\", \"position\": null, \"faultCode\": null",
            "\"batteryPercent\": 100.01, \"lockState\": \"locked\", \"position\": null, \"faultCode\": null",
            "\"batteryPercent\": \"80\", \"lockState\": \"locked\", \"position\": null, \"faultCode\": null",
            "\"batteryPercent\": 80, \"lockState\": \"open\", \"position\": null, \"faultCode\": null",
            "\"batteryPercent\": 80, \"lockState\": \"locked\", \"faultCode\": null",
            "\"batteryPercent\": 80, \"lockState\": \"locked\", \"position\": {\"lat\": 90.01, \"lon\": 0}, "
                    + "\"faultCode\": null",
            "\"batteryPercent\": 80, \"lockState\": \"locked\", \"position\": {\"lat\": 0, \"lon\": -180.01}, "
                    + "\"faultCode\": null",
            "\"batteryPercent\": 80, \"lockState\": \"locked\", \"position\": {\"lat\": 40}, \"faultCode\": null",
            "\"batteryPercent\": 80, \"lockState\": \"locked\", \"position\": null",
            "\"batteryPercent\": 80, \"lockState\": \"locked\", \"position\": null, \"faultCode\": \"flat tire\"",
        })
        void aReadingThatBreaksTheContractIsRefused(String data) {
            byte[] payload = telemetry(data);

            assertThatThrownBy(() -> messages.reading(TELEMETRY_TOPIC, payload))
                    .isInstanceOf(InvalidTelemetryMessageException.class);
        }
    }

    @Nested
    class Events {

        @Test
        void aRaisedFaultHasItsCodeSeverityAndTime() {
            Optional<VehicleFaultEvent> event = messages.faultEvent(EVENTS_TOPIC, event("FAULT_RAISED", "WARNING",
                    "\"BRAKE_WEAR\""));

            assertThat(event).contains(new VehicleFaultEvent("RT-TUK-01", Instant.parse("2026-11-10T10:00:00Z"),
                    "BRAKE_WEAR", FaultSeverity.WARNING, FaultChange.RAISED));
        }

        @Test
        void aClearedFaultIsReadToo() {
            assertThat(messages.faultEvent(EVENTS_TOPIC, event("FAULT_CLEARED", "CRITICAL", "\"BATTERY_OVERHEAT\"")))
                    .map(VehicleFaultEvent::change).contains(FaultChange.CLEARED);
        }

        @Test
        void aSeverityOfALaterVersionIsUnknown() {
            Optional<VehicleFaultEvent> event = messages.faultEvent(EVENTS_TOPIC, event("FAULT_RAISED", "EMERGENCY",
                    "\"FLAT_TIRE\""));

            assertThat(event).contains(new VehicleFaultEvent("RT-TUK-01", Instant.parse("2026-11-10T10:00:00Z"),
                    "FLAT_TIRE", null, FaultChange.RAISED));
        }

        @ParameterizedTest(name = "{0} is not a fault event")
        @ValueSource(strings = {"LOCK_CHANGED", "BATTERY_SWAPPED"})
        void otherEventsAreIgnored(String eventType) {
            assertThat(messages.faultEvent(EVENTS_TOPIC, event(eventType, "INFO", "null"))).isEmpty();
        }

        @Test
        void aFaultEventWithoutFaultCodeIsRefused() {
            byte[] payload = event("FAULT_RAISED", "WARNING", "null");

            assertThatThrownBy(() -> messages.faultEvent(EVENTS_TOPIC, payload))
                    .isInstanceOf(InvalidTelemetryMessageException.class);
        }
    }

    /** SCRUM-429: the lock and unlock commands, and the simulator's replies. */
    @Nested
    class Commands {

        private static final UUID MESSAGE_ID = UUID.fromString("c3a1f8d0-6a24-4f67-b1d2-9e3e4a5b6c03");
        private static final UUID COMMAND_ID = UUID.fromString("e5b2a9c1-0d3f-4a8e-8b77-1c2d3e4f5a04");

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
            "LOCK,   fleet/joyride/vehicles/RT-TUK-01/commands/lock",
            "UNLOCK, fleet/joyride/vehicles/RT-TUK-01/commands/unlock",
        })
        void aCommandGoesToItsOwnTopic(VehicleCommand command, String topic) {
            assertThat(messages.commandTopic("RT-TUK-01", command)).isEqualTo(topic);
        }

        /** An example of a command (projI/simulator/README.md, "Commands and responses"). */
        @Test
        void aCommandHasTheEnvelopeACommandIdAndAnExpiry() {
            JsonNode command = JsonMapper.builder().build().readTree(messages.command("RT-TUK-01", MESSAGE_ID,
                    COMMAND_ID, Instant.parse("2026-11-10T10:10:00Z"), Instant.parse("2026-11-10T10:10:30Z"),
                    List.of()));

            assertThat(command.toString()).isEqualTo("{\"schemaVersion\":\"1.2.0\","
                    + "\"messageId\":\"c3a1f8d0-6a24-4f67-b1d2-9e3e4a5b6c03\",\"type\":\"command\","
                    + "\"timestamp\":\"2026-11-10T10:10:00Z\",\"fleetId\":\"joyride\",\"vehicleId\":\"RT-TUK-01\","
                    + "\"data\":{\"commandId\":\"e5b2a9c1-0d3f-4a8e-8b77-1c2d3e4f5a04\","
                    + "\"expiresAt\":\"2026-11-10T10:10:30Z\"}}");
        }

        /** SCRUM-432: an unlock carries the stops of the trip, which the vehicle rides in order. */
        @Test
        void anUnlockCarriesTheRoute() {
            JsonNode command = JsonMapper.builder().build().readTree(messages.command("RT-TUK-01", MESSAGE_ID,
                    COMMAND_ID, Instant.parse("2026-11-10T10:10:00Z"), Instant.parse("2026-11-10T10:10:30Z"),
                    List.of(new RoutePoint(new BigDecimal("40.641100"), new BigDecimal("-8.653600")),
                            new RoutePoint(new BigDecimal("40.612500"), new BigDecimal("-8.749200")))));

            assertThat(command.get("data").get("route").toString())
                    .isEqualTo("[{\"lat\":40.6411,\"lon\":-8.6536},{\"lat\":40.6125,\"lon\":-8.7492}]");
        }

        @ParameterizedTest(name = "{0} {1} {2}")
        @CsvSource(nullValues = "null", value = {
            "lock,   COMPLETED, null",
            "lock,   REJECTED,  NOT_AT_HUB",
            "unlock, REJECTED,  UNKNOWN_VEHICLE",
            "unlock, FAILED,    HARDWARE_FAULT",
        })
        void aReplyHasItsCommandStatusAndReason(String command, String status, String reason) {
            CommandReply reply = messages.reply(RESPONSES_TOPIC, response(command, status,
                    reason == null ? "null" : "\"" + reason + "\""));

            assertThat(reply).isEqualTo(new CommandReply("RT-TUK-01", COMMAND_ID, command, status, reason));
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "an unknown status            | lock | DONE      | null",
            "a reason that is not a code  | lock | REJECTED  | 'not at hub'",
            "a command that is not a name | LOCK | COMPLETED | null",
        })
        void aReplyThatBreaksTheContractIsRefused(String why, String command, String status, String reason) {
            byte[] payload = response(command, status, "null".equals(reason) ? reason : "\"" + reason + "\"");

            assertThatThrownBy(() -> messages.reply(RESPONSES_TOPIC, payload))
                    .isInstanceOf(InvalidTelemetryMessageException.class);
        }

        @Test
        void aReplyWhoseCommandIdIsNotAUuidIsRefused() {
            byte[] payload = message("1.0.0", "response", "joyride", "RT-TUK-01", "2026-11-10T10:10:01Z",
                    "{\"commandId\": \"42\", \"command\": \"lock\", \"status\": \"COMPLETED\", \"reason\": null}");

            assertThatThrownBy(() -> messages.reply(RESPONSES_TOPIC, payload))
                    .isInstanceOf(InvalidTelemetryMessageException.class);
        }

        private static byte[] response(String command, String status, String reason) {
            return message("1.0.0", "response", "joyride", "RT-TUK-01", "2026-11-10T10:10:01Z",
                    "{\"commandId\": \"" + COMMAND_ID + "\", \"command\": \"" + command + "\", \"status\": \""
                            + status + "\", \"reason\": " + reason + "}");
        }
    }

    /** The envelope every message shares. */
    /** SCRUM-432: the fleet the backend gives the simulator, and its hello when it starts. */
    @Nested
    class Fleet {

        private static final UUID MESSAGE_ID = UUID.fromString("c3a1f8d0-6a24-4f67-b1d2-9e3e4a5b6c03");

        @Test
        void theFleetGoesToTheSimulatorsTopic() {
            assertThat(messages.fleetTopic()).isEqualTo("fleet/joyride/simulator/fleet");
        }

        @Test
        void theFleetHasEachVehiclesLastStateAndHub() {
            SimulatedHub ria = new SimulatedHub("hub-1", new BigDecimal("40.641100"), new BigDecimal("-8.653600"));
            JsonNode fleet = JsonMapper.builder().build().readTree(messages.fleet(List.of(
                    new SimulatedVehicle("RT-MOL-01", "ELECTRIC", new BigDecimal("84.50"), new BigDecimal("40.614300"),
                            new BigDecimal("-8.751400"), ria, "FLAT_TIRE"),
                    new SimulatedVehicle("RT-MOL-6", null, null, null, null, ria, null)),
                    MESSAGE_ID, Instant.parse("2026-11-10T10:10:00Z")));

            assertThat(fleet.toString()).isEqualTo("{\"schemaVersion\":\"1.2.0\","
                    + "\"messageId\":\"c3a1f8d0-6a24-4f67-b1d2-9e3e4a5b6c03\",\"type\":\"fleet\","
                    + "\"timestamp\":\"2026-11-10T10:10:00Z\",\"fleetId\":\"joyride\",\"data\":{\"vehicles\":["
                    + "{\"vehicleId\":\"RT-MOL-01\",\"energyType\":\"ELECTRIC\",\"batteryPercent\":84.5,"
                    + "\"position\":{\"lat\":40.6143,\"lon\":-8.7514},"
                    + "\"hub\":{\"id\":\"hub-1\",\"lat\":40.6411,\"lon\":-8.6536},\"faultCode\":\"FLAT_TIRE\"},"
                    + "{\"vehicleId\":\"RT-MOL-6\",\"energyType\":null,\"batteryPercent\":null,\"position\":null,"
                    + "\"hub\":{\"id\":\"hub-1\",\"lat\":40.6411,\"lon\":-8.6536},\"faultCode\":null}]}}");
        }

        /** SCRUM-432 (1.2.0): a vehicle on a trip goes with its trip's stops, so a restarted simulator rides on. */
        @Test
        void aVehicleOnATripHasItsRoute() {
            JsonNode fleet = JsonMapper.builder().build().readTree(messages.fleet(List.of(
                    new SimulatedVehicle("RT-MOL-01", "ELECTRIC", null, null, null,
                            new SimulatedHub("hub-1", new BigDecimal("40.641100"), new BigDecimal("-8.653600")), null,
                            List.of(new RoutePoint(new BigDecimal("40.612500"), new BigDecimal("-8.749200"))))),
                    MESSAGE_ID, Instant.parse("2026-11-10T10:10:00Z")));

            assertThat(fleet.get("data").get("vehicles").get(0).get("route").toString())
                    .isEqualTo("[{\"lat\":40.6125,\"lon\":-8.7492}]");
        }

        @Test
        void aHelloOfTheFleetIsRead() {
            messages.hello("fleet/joyride/simulator/hello", utf8("{\"schemaVersion\": \"1.1.0\", \"messageId\": \""
                    + MESSAGE_ID + "\", \"type\": \"hello\", \"timestamp\": \"2026-11-10T10:10:00Z\", "
                    + "\"fleetId\": \"joyride\", \"data\": {}}"));
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "another fleet,   fleet/joyride/simulator/hello, other,   hello",
            "another type,    fleet/joyride/simulator/hello, joyride, telemetry",
            "another topic,   fleet/joyride/simulator/fleet, joyride, hello",
        })
        void aHelloThatBreaksTheContractIsRefused(String why, String topic, String fleet, String type) {
            byte[] hello = utf8("{\"schemaVersion\": \"1.1.0\", \"messageId\": \"" + MESSAGE_ID + "\", \"type\": \""
                    + type + "\", \"timestamp\": \"2026-11-10T10:10:00Z\", \"fleetId\": \"" + fleet
                    + "\", \"data\": {}}");

            assertThatThrownBy(() -> messages.hello(topic, hello)).isInstanceOf(InvalidTelemetryMessageException.class);
        }
    }

    @Nested
    class Envelope {

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "another major version | 2.0.0 | telemetry | joyride | RT-TUK-01 | 2026-11-10T10:00:00Z",
            "an event on the telemetry topic | 1.0.0 | event | joyride | RT-TUK-01 | 2026-11-10T10:00:00Z",
            "another fleet in the payload | 1.0.0 | telemetry | other | RT-TUK-01 | 2026-11-10T10:00:00Z",
            "another vehicle in the payload | 1.0.0 | telemetry | joyride | RT-TUK-02 | 2026-11-10T10:00:00Z",
            "a time that is not UTC ISO 8601 | 1.0.0 | telemetry | joyride | RT-TUK-01 | 10/11/2026 10:00",
        })
        void aMessageWhoseEnvelopeBreaksTheContractIsRefused(String why, String version, String type, String fleet,
                String vehicle, String timestamp) {
            byte[] payload = message(version, type, fleet, vehicle, timestamp, "{\"batteryPercent\": 80, "
                    + "\"lockState\": \"locked\", \"position\": null, \"faultCode\": null}");

            assertThatThrownBy(() -> messages.reading(TELEMETRY_TOPIC, payload))
                    .isInstanceOf(InvalidTelemetryMessageException.class);
        }

        @Test
        void aMinorVersionOfTheContractIsRead() {
            byte[] payload = message("1.3.0", "telemetry", "joyride", "RT-TUK-01", "2026-11-10T10:00:00Z",
                    "{\"batteryPercent\": 80, \"lockState\": \"locked\", \"position\": null, \"faultCode\": null}");

            assertThat(messages.reading(TELEMETRY_TOPIC, payload).energyLevel()).isEqualByComparingTo("80");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"not json", "[1, 2]", "{\"schemaVersion\": 1}", "{\"schemaVersion\": \"1.0.0\", "
                + "\"type\": \"telemetry\", \"fleetId\": \"joyride\", \"vehicleId\": \"RT-TUK-01\", "
                + "\"timestamp\": \"2026-11-10T10:00:00Z\", \"data\": 5}"})
        void aPayloadThatIsNotAContractMessageIsRefused(String payload) {
            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);

            assertThatThrownBy(() -> messages.reading(TELEMETRY_TOPIC, bytes))
                    .isInstanceOf(InvalidTelemetryMessageException.class);
        }

        @Test
        void aTopicWithAnotherShapeIsRefused() {
            byte[] payload = telemetry("\"batteryPercent\": 80, \"lockState\": \"locked\", \"position\": null, "
                    + "\"faultCode\": null");

            assertThatThrownBy(() -> messages.reading("fleet/joyride/RT-TUK-01/telemetry", payload))
                    .isInstanceOf(InvalidTelemetryMessageException.class);
        }

        @Test
        void aVehicleIdThatIsNotAContractIdentifierIsRefused() {
            byte[] payload = message("1.0.0", "telemetry", "joyride", "RT TUK 01", "2026-11-10T10:00:00Z",
                    "{\"batteryPercent\": 80, \"lockState\": \"locked\", \"position\": null, \"faultCode\": null}");

            assertThatThrownBy(() -> messages.reading("fleet/joyride/vehicles/RT TUK 01/telemetry", payload))
                    .isInstanceOf(InvalidTelemetryMessageException.class);
        }
    }

    private static byte[] telemetry(String data) {
        return message("1.0.0", "telemetry", "joyride", "RT-TUK-01", "2026-11-10T10:00:00Z", "{" + data + "}");
    }

    private static byte[] event(String eventType, String severity, String faultCode) {
        return message("1.0.0", "event", "joyride", "RT-TUK-01", "2026-11-10T10:00:00Z",
                "{\"eventType\": \"" + eventType + "\", \"severity\": \"" + severity + "\", \"faultCode\": "
                        + faultCode + ", \"lockState\": null, \"description\": \"Synthetic test event\"}");
    }

    private static byte[] message(String version, String type, String fleet, String vehicle, String timestamp,
            String data) {
        return ("{\"schemaVersion\": \"" + version + "\", \"messageId\": \"7d9f2c4e-3b1a-4e55-9a60-0c1f8f6b1a01\", "
                + "\"type\": \"" + type + "\", \"timestamp\": \"" + timestamp + "\", \"fleetId\": \"" + fleet
                + "\", \"vehicleId\": \"" + vehicle + "\", \"data\": " + data + "}").getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
