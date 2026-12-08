package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.adapter.telemetry.InvalidTelemetryMessageException;
import ua.tqs.joyride.adapter.telemetry.SimulatorMessages;
import ua.tqs.joyride.entity.operator.FaultSeverity;
import ua.tqs.joyride.service.telemetry.FaultChange;
import ua.tqs.joyride.service.telemetry.VehicleFaultEvent;
import ua.tqs.joyride.service.telemetry.VehicleReading;

/**
 * The fleet simulator's messages, contract 1.0.0 (SCRUM-264): what the adapter reads, and what it refuses. The
 * examples follow the contract's own (github.com/o-reis/tqs-telemetry-simulator, contract/README.md).
 */
class SimulatorMessagesTest {

    private static final String TELEMETRY_TOPIC = "fleet/joyride/vehicles/RT-TUK-01/telemetry";
    private static final String EVENTS_TOPIC = "fleet/joyride/vehicles/RT-TUK-01/events";

    private final SimulatorMessages messages = new SimulatorMessages(JsonMapper.builder().build(), "joyride");

    @Test
    void subscribesToEveryVehiclesTelemetryAndEventsOfItsFleet() {
        assertThat(messages.subscriptions())
                .containsExactly("fleet/joyride/vehicles/+/telemetry", "fleet/joyride/vehicles/+/events");
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({
        "fleet/joyride/vehicles/RT-TUK-01/telemetry, telemetry",
        "fleet/joyride/vehicles/RT-TUK-01/events,    events",
        "fleet/joyride/vehicles/RT-TUK-01/responses, ''",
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
                    "FLAT_TIRE"));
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

    /** The envelope every message shares. */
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
}
