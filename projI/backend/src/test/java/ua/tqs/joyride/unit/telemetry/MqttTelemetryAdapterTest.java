package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.adapter.telemetry.MqttTelemetryAdapter;
import ua.tqs.joyride.adapter.telemetry.SimulatorMessages;
import ua.tqs.joyride.config.TelemetryProperties;
import ua.tqs.joyride.entity.operator.FaultSeverity;
import ua.tqs.joyride.service.telemetry.FaultChange;
import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters;
import ua.tqs.joyride.service.telemetry.TelemetryPort;
import ua.tqs.joyride.service.telemetry.VehicleFaultEvent;
import ua.tqs.joyride.service.telemetry.VehicleReading;

/**
 * What the telemetry adapter does with each message it receives (SCRUM-264): hands it to the port, or drops and counts
 * it, and never lets a message break the connection. The connection itself is tested against RabbitMQ
 * ({@code MqttTelemetryAdapterIT}).
 */
@ExtendWith(MockitoExtension.class)
class MqttTelemetryAdapterTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:05Z");

    @Mock
    private TelemetryPort port;

    private SimpleMeterRegistry meters;
    private MqttTelemetryAdapter adapter;

    @BeforeEach
    void setUp() {
        meters = new SimpleMeterRegistry();
        TelemetryProperties properties = new TelemetryProperties(true, "tcp://localhost:1883", null, null,
                "joyride-test", "joyride", null, null);
        adapter = new MqttTelemetryAdapter(properties,
                new SimulatorMessages(JsonMapper.builder().build(), "joyride"), port,
                new TelemetryMessageCounters(meters), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void aReadingGoesToThePort() {
        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/telemetry", message("telemetry",
                "{\"batteryPercent\": 42, \"lockState\": \"unlocked\", \"position\": {\"lat\": 40.6, \"lon\": -8.6},"
                        + " \"hubId\": null, \"faultCode\": null}"));

        verify(port).record(new VehicleReading("RT-TUK-01", Instant.parse("2026-12-05T10:00:00Z"),
                new BigDecimal("42"), false, new BigDecimal("40.6"), new BigDecimal("-8.6"), null));
    }

    @Test
    void aFaultEventGoesToThePort() {
        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/events", message("event",
                "{\"eventType\": \"FAULT_RAISED\", \"severity\": \"CRITICAL\", \"faultCode\": \"BATTERY_OVERHEAT\","
                        + " \"lockState\": null}"));

        verify(port).record(new VehicleFaultEvent("RT-TUK-01", Instant.parse("2026-12-05T10:00:00Z"),
                "BATTERY_OVERHEAT", FaultSeverity.CRITICAL, FaultChange.RAISED));
    }

    @Test
    void anotherEventIsCountedAsIgnored() {
        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/events", message("event",
                "{\"eventType\": \"LOCK_CHANGED\", \"severity\": \"INFO\", \"faultCode\": null,"
                        + " \"lockState\": \"locked\"}"));

        verifyNoInteractions(port);
        assertThat(count("fault_event", "ignored")).isEqualTo(1.0);
    }

    @Test
    void aMessageThatBreaksTheContractIsDroppedAndCounted() {
        assertThatCode(() -> adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/telemetry",
                new MqttMessage("not json".getBytes(StandardCharsets.UTF_8)))).doesNotThrowAnyException();

        verifyNoInteractions(port);
        assertThat(count("reading", "invalid")).isEqualTo(1.0);
    }

    @Test
    void aMessageOnAnUnexpectedTopicIsDroppedAndCounted() {
        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/responses", message("response", "{}"));

        verifyNoInteractions(port);
        assertThat(count("unknown", "invalid")).isEqualTo(1.0);
    }

    @Test
    void aMessageThePortCannotRecordIsDroppedAndCounted() {
        when(port.record(any(VehicleReading.class))).thenThrow(new IllegalStateException("database down"));

        assertThatCode(() -> adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/telemetry",
                message("telemetry", "{\"batteryPercent\": 42, \"lockState\": \"locked\", \"position\": null,"
                        + " \"hubId\": \"hub-01\", \"faultCode\": null}")))
                .as("an exception would make Paho drop the connection").doesNotThrowAnyException();

        assertThat(count("reading", "failed")).isEqualTo(1.0);
    }

    @Test
    void everyMessageCountsAsActivity() {
        assertThat(adapter.lastActivityAt()).isEmpty();

        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/telemetry", new MqttMessage(new byte[0]));

        assertThat(adapter.lastActivityAt()).contains(NOW);
        verify(port, never()).record(any(VehicleReading.class));
    }

    @Test
    void itIsNeitherConnectedNorRunningBeforeItStarts() {
        assertThat(adapter.isConnected()).isFalse();
        assertThat(adapter.isRunning()).isFalse();
    }

    private double count(String kind, String outcome) {
        return meters.get("joyride.telemetry.messages").tag("kind", kind).tag("outcome", outcome).counter().count();
    }

    private static MqttMessage message(String type, String data) {
        return new MqttMessage(("{\"schemaVersion\": \"1.0.0\","
                + " \"messageId\": \"0b8e5a62-5d6e-4c0a-8d11-2f6c0b9f4a02\", \"type\": \"" + type + "\","
                + " \"timestamp\": \"2026-12-05T10:00:00Z\", \"fleetId\": \"joyride\","
                + " \"vehicleId\": \"RT-TUK-01\", \"data\": " + data + "}").getBytes(StandardCharsets.UTF_8));
    }
}
