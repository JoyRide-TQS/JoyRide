package ua.tqs.joyride.unit.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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
import java.util.List;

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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.adapter.telemetry.CommandReplies;
import ua.tqs.joyride.adapter.telemetry.MqttTelemetryAdapter;
import ua.tqs.joyride.adapter.telemetry.SimulatorMessages;
import ua.tqs.joyride.config.TelemetryProperties;
import ua.tqs.joyride.entity.operator.FaultSeverity;
import ua.tqs.joyride.service.telemetry.FaultChange;
import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters;
import ua.tqs.joyride.service.telemetry.TelemetryOutcome;
import ua.tqs.joyride.service.telemetry.TelemetryPort;
import ua.tqs.joyride.service.telemetry.VehicleCommand;
import ua.tqs.joyride.service.telemetry.VehicleFaultEvent;
import ua.tqs.joyride.service.telemetry.VehicleReading;
import ua.tqs.joyride.service.telemetry.RoutePoint;
import ua.tqs.joyride.service.telemetry.SimulatedVehicle;
import ua.tqs.joyride.service.telemetry.SimulatedVehicle.SimulatedHub;
import ua.tqs.joyride.support.MutableClock;

/**
 * What the telemetry adapter does with each message it receives (SCRUM-264): hands it to the port, or drops and counts
 * it, and never lets a message break the connection. How it sends lock and unlock commands and reads their replies
 * (SCRUM-429). The connection itself is tested against RabbitMQ ({@code MqttTelemetryAdapterIT}).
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
                "joyride-test", "joyride", Duration.ofMillis(50), null, Duration.ofSeconds(30));
        return new MqttTelemetryAdapter(properties,
                new SimulatorMessages(JsonMapper.builder().build(), "joyride"), port,
                new TelemetryMessageCounters(meters), new CommandReplies(meters, Duration.ofSeconds(30), clock),
                clock) {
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
                new BigDecimal("42"), false, new BigDecimal("40.6"), new BigDecimal("-8.6"), null, false));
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
        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/status", message("status", "{}"));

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

    /** SCRUM-429 AC7: a reply to a command the backend did not send, or no longer waits for, is only counted. */
    @Test
    void aReplyToAnUnknownCommandIsIgnored() {
        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/responses", reply(
                "e5b2a9c1-0d3f-4a8e-8b77-1c2d3e4f5a04", "lock", "REJECTED", "\"NOT_AT_HUB\""));

        verifyNoInteractions(port);
        assertThat(count("command_response", "ignored")).isEqualTo(1.0);
        assertThat(replies("lock", "rejected")).isZero();
        assertThat(adapter.lastActivityAt()).as("a valid message from the simulator").contains(NOW);
    }

    @Test
    void anInvalidReplyIsDroppedAndCounted() {
        adapter.messageArrived("fleet/joyride/vehicles/RT-TUK-01/responses", reply(
                "not-a-uuid", "lock", "COMPLETED", "null"));

        assertThat(count("command_response", "invalid")).isEqualTo(1.0);
    }

    /** SCRUM-432: the simulator started and knows no vehicle; the port gives it the fleet. */
    @Test
    void aHelloFromTheSimulatorGoesToThePortAndCountsAsActivity() {
        adapter.messageArrived("fleet/joyride/simulator/hello", new MqttMessage(("{\"schemaVersion\": \"1.1.0\","
                + " \"messageId\": \"0b8e5a62-5d6e-4c0a-8d11-2f6c0b9f4a02\", \"type\": \"hello\","
                + " \"timestamp\": \"2026-12-05T10:00:00Z\", \"fleetId\": \"joyride\", \"data\": {}}")
                .getBytes(StandardCharsets.UTF_8)));

        verify(port).syncFleet();
        assertThat(adapter.lastActivityAt()).contains(NOW);
    }

    @Test
    void aHelloThatBreaksTheContractIsDroppedAndCounted() {
        adapter.messageArrived("fleet/joyride/simulator/hello", new MqttMessage("not json".getBytes(
                StandardCharsets.UTF_8)));

        verify(port, never()).syncFleet();
        assertThat(count("unknown", "invalid")).isEqualTo(1.0);
    }

    /** SCRUM-432: before it connects, the fleet is dropped; the next sync sends it again. */
    @Test
    void theFleetIsNotSentBeforeTheAdapterConnects() {
        assertThat(adapter.publish(List.of())).isFalse();
    }

    /** SCRUM-429 AC8: the broker cannot be reached; the trip that needs the command goes on. */
    @Test
    void aCommandIsNotSentBeforeTheAdapterConnects() {
        assertThatCode(() -> adapter.send("RT-TUK-01", VehicleCommand.UNLOCK)).doesNotThrowAnyException();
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

    private double replies(String command, String status) {
        return meters.get("joyride.telemetry.command.replies").tag("command", command).tag("status", status).counter()
                .count();
    }

    private static MqttMessage reply(String commandId, String command, String status, String reason) {
        return message("response", "{\"commandId\": \"" + commandId + "\", \"command\": \"" + command
                + "\", \"status\": \"" + status + "\", \"reason\": " + reason + "}");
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

    /** SCRUM-429: the commands the backend publishes, and the replies to them, against a mocked client. */
    @Nested
    class Commands {

        private final MqttAsyncClient client = mock(MqttAsyncClient.class);
        private final JsonMapper json = JsonMapper.builder().build();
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

        /** AC3: unlock goes to the vehicle's command topic with a commandId (UUID) and an expiresAt. */
        @Test
        void anUnlockIsPublishedWithACommandIdAndAnExpiry() throws MqttException {
            connected.send("RT-TUK-01", VehicleCommand.UNLOCK);

            JsonNode command = published("fleet/joyride/vehicles/RT-TUK-01/commands/unlock");
            assertThat(command.get("type").stringValue()).isEqualTo("command");
            assertThat(command.get("fleetId").stringValue()).isEqualTo("joyride");
            assertThat(command.get("vehicleId").stringValue()).isEqualTo("RT-TUK-01");
            assertThat(command.get("timestamp").stringValue()).isEqualTo("2026-12-05T10:00:05Z");
            assertThat(command.get("data").get("commandId").stringValue())
                    .matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
            assertThat(command.get("data").get("expiresAt").stringValue()).as("30 s after now")
                    .isEqualTo("2026-12-05T10:00:35Z");
        }

        /** SCRUM-432: an unlock carries the trip's stops; the vehicle rides them in order. */
        @Test
        void anUnlockCarriesTheRoute() throws MqttException {
            connected.send("RT-TUK-01", VehicleCommand.UNLOCK,
                    List.of(new RoutePoint(new BigDecimal("40.6411"), new BigDecimal("-8.6536"))));

            JsonNode command = published("fleet/joyride/vehicles/RT-TUK-01/commands/unlock");
            assertThat(command.get("data").get("route").toString()).isEqualTo("[{\"lat\":40.6411,\"lon\":-8.6536}]");
        }

        /** SCRUM-432: the fleet goes to the simulator's topic, QoS 1, not retained. */
        @Test
        void theFleetIsPublishedToTheSimulator() throws MqttException {
            boolean sent = connected.publish(List.of(new SimulatedVehicle("RT-TUK-01", "PETROL", null, null, null,
                    new SimulatedHub("hub-1", new BigDecimal("40.6411"), new BigDecimal("-8.6536")), null)));

            assertThat(sent).isTrue();

            ArgumentCaptor<byte[]> payload = ArgumentCaptor.forClass(byte[].class);
            verify(client).publish(eq("fleet/joyride/simulator/fleet"), payload.capture(), eq(1), eq(false));
            JsonNode fleet = json.readTree(payload.getValue());
            assertThat(fleet.get("type").stringValue()).isEqualTo("fleet");
            assertThat(fleet.get("data").get("vehicles").get(0).get("vehicleId").stringValue()).isEqualTo("RT-TUK-01");
        }

        @Test
        void aFleetThatCannotBePublishedIsDropped() throws MqttException {
            when(client.publish(anyString(), any(byte[].class), anyInt(), anyBoolean()))
                    .thenThrow(new MqttException(MqttException.REASON_CODE_CLIENT_NOT_CONNECTED));

            assertThat(connected.publish(List.of())).isFalse();
        }

        /** AC7: a rejected reply is logged and counted by command and status. */
        @Test
        void aReplyToACommandSentIsCountedByCommandAndStatus() throws MqttException {
            connected.send("RT-TUK-01", VehicleCommand.LOCK);
            String commandId = published("fleet/joyride/vehicles/RT-TUK-01/commands/lock").get("data")
                    .get("commandId").stringValue();

            connected.messageArrived("fleet/joyride/vehicles/RT-TUK-01/responses",
                    reply(commandId, "lock", "REJECTED", "\"NOT_AT_HUB\""));
            connected.messageArrived("fleet/joyride/vehicles/RT-TUK-01/responses",
                    reply(commandId, "lock", "REJECTED", "\"NOT_AT_HUB\""));

            assertThat(replies("lock", "rejected")).isEqualTo(1.0);
            assertThat(count("command_response", "applied")).isEqualTo(1.0);
            assertThat(count("command_response", "ignored")).as("the same reply again").isEqualTo(1.0);
        }

        /** AC7: a reply that comes after the command expired is ignored, even if no other command was sent since. */
        @Test
        void aReplyAfterTheCommandExpiredIsIgnored() throws MqttException {
            connected.send("RT-TUK-01", VehicleCommand.LOCK);
            String commandId = published("fleet/joyride/vehicles/RT-TUK-01/commands/lock").get("data")
                    .get("commandId").stringValue();
            clock.setInstant(clock.instant().plusSeconds(31));

            connected.messageArrived("fleet/joyride/vehicles/RT-TUK-01/responses",
                    reply(commandId, "lock", "COMPLETED", "null"));

            assertThat(replies("lock", "completed")).isZero();
            assertThat(count("command_response", "ignored")).isEqualTo(1.0);
        }

        /** AC7: a reply that comes exactly when the command expires is still counted. */
        @Test
        void aReplyAsTheCommandExpiresIsStillCounted() throws MqttException {
            connected.send("RT-TUK-01", VehicleCommand.LOCK);
            String commandId = published("fleet/joyride/vehicles/RT-TUK-01/commands/lock").get("data")
                    .get("commandId").stringValue();
            clock.setInstant(clock.instant().plusSeconds(30));

            connected.messageArrived("fleet/joyride/vehicles/RT-TUK-01/responses",
                    reply(commandId, "lock", "COMPLETED", "null"));

            assertThat(replies("lock", "completed")).isEqualTo(1.0);
        }

        /** AC8: a command the broker does not take is logged; the caller goes on. */
        @Test
        void aCommandThatCannotBePublishedIsDropped() throws MqttException {
            when(client.publish(anyString(), any(byte[].class), anyInt(), anyBoolean(), isNull(),
                    any(IMqttActionListener.class)))
                    .thenThrow(new MqttException(MqttException.REASON_CODE_CLIENT_NOT_CONNECTED));

            assertThatCode(() -> connected.send("RT-TUK-01", VehicleCommand.LOCK)).doesNotThrowAnyException();
        }

        private JsonNode published(String topic) throws MqttException {
            ArgumentCaptor<byte[]> payload = ArgumentCaptor.forClass(byte[].class);
            verify(client).publish(eq(topic), payload.capture(), eq(1), eq(false), isNull(),
                    any(IMqttActionListener.class));
            return json.readTree(payload.getValue());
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

        /** SCRUM-432: a simulator that started before the backend subscribed said hello to no one. */
        @Test
        void onceSubscribedTheFleetIsSyncedAtOnce() throws MqttException {
            connected.connectComplete(false, "tcp://localhost:1883");

            subscriptionListener(1).onSuccess(granted(1, 1, 1, 1));

            verify(port).syncFleet();
        }

        @Test
        void aRefusedSubscriptionSyncsNothing() throws MqttException {
            connected.connectComplete(false, "tcp://localhost:1883");

            subscriptionListener(1).onSuccess(granted(1, 0x80, 1, 1));

            verify(port, never()).syncFleet();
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
