package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import ua.tqs.joyride.service.telemetry.TelemetryOutcome;
import ua.tqs.joyride.service.telemetry.TelemetryPort;
import ua.tqs.joyride.service.telemetry.VehicleFaultEvent;
import ua.tqs.joyride.service.telemetry.VehicleReading;
import ua.tqs.joyride.support.MutableClock;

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
    private MutableClock clock;
    private MqttTelemetryAdapter adapter;

    @BeforeEach
    void setUp() {
        meters = new SimpleMeterRegistry();
        clock = new MutableClock(NOW, ZoneOffset.UTC);
        adapter = adapterWith(null);
    }

    /** The adapter; with {@code client}, start() uses it instead of connecting to a broker. */
    private MqttTelemetryAdapter adapterWith(MqttAsyncClient client) {
        TelemetryProperties properties = new TelemetryProperties(true, "tcp://localhost:1883", null, null,
                "joyride-test", "joyride", Duration.ofMillis(50), null);
        return new MqttTelemetryAdapter(properties,
                new SimulatorMessages(JsonMapper.builder().build(), "joyride"), port,
                new TelemetryMessageCounters(meters), clock) {
            @Override
            protected MqttAsyncClient newClient(String brokerUrl, String clientId) throws MqttException {
                return client == null ? super.newClient(brokerUrl, clientId) : client;
            }
        };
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
    void aMessageThePortFailsToRecordOnceIsRecordedOnTheNextAttempt() {
        when(port.record(any(VehicleFaultEvent.class)))
                .thenThrow(new IllegalStateException("lock timeout"))
                .thenReturn(TelemetryOutcome.APPLIED);

        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/events", message("event",
                "{\"eventType\": \"FAULT_RAISED\", \"severity\": \"CRITICAL\", \"faultCode\": \"BATTERY_OVERHEAT\","
                        + " \"lockState\": null}"));

        verify(port, times(2)).record(any(VehicleFaultEvent.class));
        assertThat(count("fault_event", "failed")).as("the event was not lost").isZero();
    }

    /** A long outage: one message pays for the retries, the next ones fail at once until the port records again. */
    @Test
    void whileThePortKeepsFailingMessagesAreNotTriedAgain() {
        when(port.record(any(VehicleReading.class)))
                .thenThrow(new IllegalStateException("database down"))
                .thenThrow(new IllegalStateException("database down"))
                .thenThrow(new IllegalStateException("database down"))
                .thenThrow(new IllegalStateException("database down"))
                .thenReturn(TelemetryOutcome.APPLIED)
                .thenThrow(new IllegalStateException("lock timeout"))
                .thenReturn(TelemetryOutcome.APPLIED);
        MqttMessage reading = message("telemetry", "{\"batteryPercent\": 42, \"lockState\": \"locked\","
                + " \"position\": null, \"hubId\": \"hub-01\", \"faultCode\": null}");

        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/telemetry", reading);
        verify(port, times(3)).record(any(VehicleReading.class));
        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/telemetry", reading);
        verify(port, times(4)).record(any(VehicleReading.class));
        assertThat(count("reading", "failed")).isEqualTo(2.0);

        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/telemetry", reading);
        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/telemetry", reading);

        verify(port, times(7)).record(any(VehicleReading.class));
        assertThat(count("reading", "failed")).as("recorded again, so the next failure was retried").isEqualTo(2.0);
    }

    @Test
    void aMessageThePortCannotRecordIsDroppedAndCounted() {
        when(port.record(any(VehicleReading.class))).thenThrow(new IllegalStateException("database down"));

        assertThatCode(() -> adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/telemetry",
                message("telemetry", "{\"batteryPercent\": 42, \"lockState\": \"locked\", \"position\": null,"
                        + " \"hubId\": \"hub-01\", \"faultCode\": null}")))
                .as("an exception would make Paho drop the connection").doesNotThrowAnyException();

        assertThat(count("reading", "failed")).isEqualTo(1.0);
        verify(port, times(3)).record(any(VehicleReading.class));
    }

    @Test
    void aValidMessageCountsAsActivity() {
        assertThat(adapter.lastActivityAt()).isEmpty();

        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/events", message("event",
                "{\"eventType\": \"LOCK_CHANGED\", \"severity\": \"INFO\", \"faultCode\": null,"
                        + " \"lockState\": \"locked\"}"));

        assertThat(adapter.lastActivityAt()).contains(NOW);
    }

    @Test
    void aValidMessageThePortCannotRecordStillCountsAsActivity() {
        when(port.record(any(VehicleReading.class))).thenThrow(new IllegalStateException("database down"));

        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/telemetry", message("telemetry",
                "{\"batteryPercent\": 42, \"lockState\": \"locked\", \"position\": null,"
                        + " \"hubId\": \"hub-01\", \"faultCode\": null}"));

        assertThat(adapter.lastActivityAt()).as("the simulator works; the database does not").contains(NOW);
    }

    @Test
    void aMessageThatBreaksTheContractIsNotActivity() {
        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/telemetry", new MqttMessage(new byte[0]));
        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/responses", message("response", "{}"));

        assertThat(adapter.lastActivityAt()).as("it does not show that the simulator works").isEmpty();
        verify(port, never()).record(any(VehicleReading.class));
    }

    @Test
    void theFirstConnectionCountsAsActivity() {
        adapter.connectComplete(false, "tcp://localhost:1883");

        assertThat(adapter.lastActivityAt()).contains(NOW);
    }

    @Test
    void reconnectingToTheBrokerIsNotActivity() {
        adapter.connectComplete(false, "tcp://localhost:1883");
        clock.setInstant(NOW.plusSeconds(300));

        adapter.connectComplete(true, "tcp://localhost:1883");

        assertThat(adapter.lastActivityAt()).as("it says nothing of the simulator, which may still be silent")
                .contains(NOW);
    }

    @Test
    void itCanBeStoppedBeforeItStarts() {
        assertThatCode(adapter::stop).doesNotThrowAnyException();
        assertThat(adapter.isRunning()).isFalse();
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

    /** Spring may stop the adapter and start it again: it then keeps trying to reach the broker. */
    @Test
    void afterARestartItStillTriesToConnectAgain() throws MqttException {
        MqttAsyncClient unreachable = mock(MqttAsyncClient.class);
        when(unreachable.connect(any(MqttConnectOptions.class), isNull(), any(IMqttActionListener.class)))
                .thenThrow(new MqttException(MqttException.REASON_CODE_SERVER_CONNECT_ERROR));
        MqttTelemetryAdapter restarted = adapterWith(unreachable);
        restarted.start();
        restarted.stop();

        assertThatCode(restarted::start).doesNotThrowAnyException();
        try {
            verify(unreachable, timeout(2000).atLeast(3)).connect(any(MqttConnectOptions.class), isNull(),
                    any(IMqttActionListener.class));
        } finally {
            restarted.stop();
        }
    }

    /** The subscription made on each connection, against a mocked client: it must not fail silently. */
    @Nested
    class Subscription {

        private final MqttAsyncClient client = mock(MqttAsyncClient.class);
        private MqttTelemetryAdapter connected;

        @BeforeEach
        void connect() {
            when(client.isConnected()).thenReturn(true);
            connected = adapterWith(client);
            connected.start();
        }

        @AfterEach
        void stop() throws MqttException {
            when(client.disconnect()).thenReturn(mock(IMqttToken.class));
            connected.stop();
        }

        @Test
        void aGrantedSubscriptionIsNotTriedAgain() throws MqttException {
            connected.connectComplete(false, "tcp://localhost:1883");

            subscriptionListener(1).onSuccess(granted(1, 1));

            verify(client, after(200).times(1)).subscribe(any(String[].class), any(int[].class), isNull(),
                    any(IMqttActionListener.class));
        }

        @Test
        void aSubscriptionTheBrokerRefusesIsTriedAgain() throws MqttException {
            connected.connectComplete(false, "tcp://localhost:1883");

            subscriptionListener(1).onSuccess(granted(1, 0x80));

            subscriptionListener(2);
        }

        @Test
        void aSubscriptionThatFailsIsTriedAgain() throws MqttException {
            connected.connectComplete(false, "tcp://localhost:1883");

            subscriptionListener(1).onFailure(mock(IMqttToken.class),
                    new MqttException(MqttException.REASON_CODE_CLIENT_TIMEOUT));

            subscriptionListener(2);
        }

        /** The listener of the last of the {@code times} subscriptions, waiting for it. */
        private IMqttActionListener subscriptionListener(int times) throws MqttException {
            ArgumentCaptor<IMqttActionListener> listener = ArgumentCaptor.forClass(IMqttActionListener.class);
            verify(client, timeout(2000).times(times)).subscribe(any(String[].class), any(int[].class), isNull(),
                    listener.capture());
            return listener.getValue();
        }

        private static IMqttToken granted(int... qos) {
            IMqttToken token = mock(IMqttToken.class);
            when(token.getGrantedQos()).thenReturn(qos);
            return token;
        }
    }
}
