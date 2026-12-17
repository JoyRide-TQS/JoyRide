package ua.tqs.joyride.integration.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.eclipse.paho.client.mqttv3.IMqttMessageListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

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

/**
 * The telemetry adapter against the platform's real broker (SCRUM-264): RabbitMQ with the MQTT plugin and the
 * configuration of projI/rabbitmq. A test client publishes what the fleet simulator would, and receives the commands
 * the adapter sends it (SCRUM-429); a recording port stands for the services.
 */
@Testcontainers
class MqttTelemetryAdapterIT {

    private static final String USER = "joyride-test";
    private static final String PASSWORD = "test-only-password";
    private static final String FLEET = "joyride";
    private static final Duration WAIT = Duration.ofSeconds(15);

    @Container
    static final GenericContainer<?> RABBITMQ = new GenericContainer<>(
            DockerImageName.parse("rabbitmq:4.4.1-management-alpine"))
            .withEnv("RABBITMQ_DEFAULT_USER", USER)
            .withEnv("RABBITMQ_DEFAULT_PASS", PASSWORD)
            .withCopyFileToContainer(MountableFile.forHostPath("../rabbitmq/enabled_plugins"),
                    "/etc/rabbitmq/enabled_plugins")
            .withCopyFileToContainer(MountableFile.forHostPath("../rabbitmq/rabbitmq.conf"),
                    "/etc/rabbitmq/conf.d/20-joyride.conf")
            .withExposedPorts(1883)
            .waitingFor(Wait.forLogMessage(".*Server startup complete.*", 1))
            .withStartupTimeout(Duration.ofMinutes(2));

    private final RecordingPort port = new RecordingPort();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final List<MqttTelemetryAdapter> adapters = new CopyOnWriteArrayList<>();
    private MqttClient simulator;

    @BeforeEach
    void connectTheSimulator() throws MqttException {
        simulator = new MqttClient(brokerUrl(), "simulator-" + System.nanoTime(), new MemoryPersistence());
        simulator.connect(simulatorOptions());
    }

    @AfterEach
    void disconnect() throws MqttException {
        adapters.forEach(MqttTelemetryAdapter::stop);
        simulator.disconnect();
        simulator.close();
    }

    @Test
    void handsTheSimulatorsReadingsAndFaultEventsToThePort() throws MqttException {
        MqttTelemetryAdapter adapter = started("joyride-it-live", PASSWORD);
        await().atMost(WAIT).until(adapter::isConnected);
        // The subscription is made right after connecting; a retained reading would hide a late one
        await().atMost(WAIT).untilAsserted(() -> {
            publish("RT-TUK-01", "events", event("RT-TUK-01", "2026-12-05T10:00:00Z"));
            assertThat(port.events).isNotEmpty();
        });

        publish("RT-MOL-01", "telemetry", telemetry("RT-MOL-01", "2026-12-05T10:00:10Z", 64.5));

        await().atMost(WAIT).untilAsserted(() -> assertThat(port.readings).contains(new VehicleReading("RT-MOL-01",
                Instant.parse("2026-12-05T10:00:10Z"), new BigDecimal("64.5"), true, new BigDecimal("40.6411"),
                new BigDecimal("-8.6536"), null, true)));
        assertThat(port.events.getFirst()).isEqualTo(new VehicleFaultEvent("RT-TUK-01",
                Instant.parse("2026-12-05T10:00:00Z"), "FLAT_TIRE", FaultSeverity.WARNING, FaultChange.RAISED));
    }

    @Test
    void eventsPublishedWhileTheBackendIsDownArriveWhenItComesBack() throws MqttException {
        MqttTelemetryAdapter first = started("joyride-it-session", PASSWORD);
        await().atMost(WAIT).until(first::isConnected);
        await().atMost(WAIT).untilAsserted(() -> {
            publish("DK-KRT-01", "events", event("DK-KRT-01", "2026-12-05T09:59:00Z"));
            assertThat(port.events).isNotEmpty();
        });
        first.stop();
        port.events.clear();

        publish("DK-KRT-02", "events", event("DK-KRT-02", "2026-12-05T10:00:00Z"));
        started("joyride-it-session", PASSWORD);

        // Only DK-KRT-02's event was published while it was down; DK-KRT-01's may be delivered again (QoS 1)
        await().atMost(WAIT).untilAsserted(() -> assertThat(port.events)
                .extracting(VehicleFaultEvent::vehicleCode).contains("DK-KRT-02"));
    }

    /**
     * SCRUM-429 AC3, AC7: the unlock reaches the vehicle's command topic through the broker, and the simulator's
     * rejection comes back on .../responses and is counted.
     */
    @Test
    void sendsACommandToTheSimulatorAndCountsItsReply() throws MqttException {
        List<JsonNode> commands = new CopyOnWriteArrayList<>();
        JsonMapper json = JsonMapper.builder().build();
        simulator.subscribe("fleet/" + FLEET + "/vehicles/+/commands/+", 1,
                (topic, message) -> commands.add(json.readTree(message.getPayload())));
        MqttTelemetryAdapter adapter = started("joyride-it-commands", PASSWORD);
        await().atMost(WAIT).until(adapter::isConnected);

        adapter.send("DK-KRT-01", VehicleCommand.UNLOCK);

        await().atMost(WAIT).until(() -> !commands.isEmpty());
        JsonNode unlock = commands.getFirst();
        assertThat(unlock.get("vehicleId").stringValue()).isEqualTo("DK-KRT-01");
        String commandId = unlock.get("data").get("commandId").stringValue();
        // The subscription to the replies is made right after connecting: reply until one is counted
        await().atMost(WAIT).untilAsserted(() -> {
            publish("DK-KRT-01", "responses", envelope("response", "DK-KRT-01", "2026-12-05T10:00:01Z",
                    "{\"commandId\": \"" + commandId + "\", \"command\": \"unlock\", \"status\": \"REJECTED\", "
                            + "\"reason\": \"VEHICLE_FAULT\"}"));
            assertThat(meters.get(CommandReplies.METRIC).tag("command", "unlock").tag("status", "rejected").counter()
                    .count()).isEqualTo(1.0);
        });
    }

    /**
     * SCRUM-432: the unlock carries the trip's route; the fleet reaches the simulator; and the simulator's hello, like
     * the backend's own subscription, asks for the fleet.
     */
    @Test
    void sendsTheRouteAndTheFleetAndHearsTheSimulatorsHello() throws MqttException {
        List<String> received = new CopyOnWriteArrayList<>();
        simulator.subscribe(new String[] {"fleet/" + FLEET + "/vehicles/+/commands/+", "fleet/" + FLEET
                + "/simulator/fleet"}, new int[] {1, 1}, new IMqttMessageListener[] {
                    (topic, message) -> received.add(new String(message.getPayload(), StandardCharsets.UTF_8)),
                    (topic, message) -> received.add(new String(message.getPayload(), StandardCharsets.UTF_8))});
        MqttTelemetryAdapter adapter = started("joyride-it-fleet", PASSWORD);
        await().atMost(WAIT).until(() -> port.syncs.get() >= 1);

        adapter.send("DK-KRT-01", VehicleCommand.UNLOCK,
                List.of(new RoutePoint(new BigDecimal("40.6411"), new BigDecimal("-8.6536"))));
        adapter.publish(List.of(new SimulatedVehicle("DK-KRT-01", "PETROL", null, null, null,
                new SimulatedHub("hub-1", new BigDecimal("40.6411"), new BigDecimal("-8.6536")), null)));

        await().atMost(WAIT).untilAsserted(() -> assertThat(received)
                .anyMatch(payload -> payload.contains("\"route\":[{\"lat\":40.6411,\"lon\":-8.6536}]"))
                .anyMatch(payload -> payload.contains("\"type\":\"fleet\"") && payload.contains("DK-KRT-01")));

        int before = port.syncs.get();
        simulator.publish("fleet/" + FLEET + "/simulator/hello", ("{\"schemaVersion\": \"1.1.0\", \"messageId\": \""
                + UUID.randomUUID() + "\", \"type\": \"hello\", \"timestamp\": \"2026-12-15T17:00:00Z\", "
                + "\"fleetId\": \"" + FLEET + "\", \"data\": {}}").getBytes(StandardCharsets.UTF_8), 1, false);
        await().atMost(WAIT).until(() -> port.syncs.get() > before);
    }

    @Test
    void aWrongPasswordIsRefusedAndTheBackendKeepsRunning() {
        MqttTelemetryAdapter adapter = started("joyride-it-refused", "wrong-password");

        await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(5))
                .until(() -> !adapter.isConnected() && adapter.isRunning());
    }

    private MqttTelemetryAdapter started(String clientId, String password) {
        TelemetryProperties properties = new TelemetryProperties(true, brokerUrl(), USER, password, clientId, FLEET,
                Duration.ofMillis(500), null, null);
        MqttTelemetryAdapter adapter = new MqttTelemetryAdapter(properties,
                new SimulatorMessages(JsonMapper.builder().build(), FLEET), port,
                new TelemetryMessageCounters(meters), new CommandReplies(meters, Duration.ofSeconds(30),
                        Clock.systemUTC()), Clock.systemUTC());
        adapters.add(adapter);
        adapter.start();
        return adapter;
    }

    private void publish(String vehicle, String kind, String payload) throws MqttException {
        simulator.publish("fleet/" + FLEET + "/vehicles/" + vehicle + "/" + kind,
                payload.getBytes(StandardCharsets.UTF_8), 1, false);
    }

    private static String brokerUrl() {
        return "tcp://" + RABBITMQ.getHost() + ":" + RABBITMQ.getMappedPort(1883);
    }

    private static MqttConnectOptions simulatorOptions() {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setUserName(USER);
        options.setPassword(PASSWORD.toCharArray());
        return options;
    }

    private static String telemetry(String vehicle, String timestamp, double battery) {
        return envelope("telemetry", vehicle, timestamp, "{\"batteryPercent\": " + battery + ", \"lockState\": "
                + "\"locked\", \"position\": {\"lat\": 40.6411, \"lon\": -8.6536}, \"hubId\": \"hub-ria\", "
                + "\"faultCode\": null, \"speedKmh\": 0}");
    }

    private static String event(String vehicle, String timestamp) {
        return envelope("event", vehicle, timestamp, "{\"eventType\": \"FAULT_RAISED\", \"severity\": "
                + "\"WARNING\", \"faultCode\": \"FLAT_TIRE\", \"lockState\": null}");
    }

    private static String envelope(String type, String vehicle, String timestamp, String data) {
        return "{\"schemaVersion\": \"1.0.0\", \"messageId\": \"" + UUID.randomUUID() + "\", \"type\": \""
                + type + "\", \"timestamp\": \"" + timestamp + "\", \"fleetId\": \"" + FLEET + "\", \"vehicleId\": \""
                + vehicle + "\", \"data\": " + data + "}";
    }

    /** Stands for the services: keeps what the adapter hands over. */
    private static final class RecordingPort implements TelemetryPort {

        private final List<VehicleReading> readings = new CopyOnWriteArrayList<>();
        private final List<VehicleFaultEvent> events = new CopyOnWriteArrayList<>();
        private final AtomicInteger syncs = new AtomicInteger();

        @Override
        public TelemetryOutcome record(VehicleReading reading) {
            readings.add(reading);
            return TelemetryOutcome.APPLIED;
        }

        @Override
        public TelemetryOutcome record(VehicleFaultEvent event) {
            events.add(event);
            return TelemetryOutcome.APPLIED;
        }

        @Override
        public void syncFleet() {
            syncs.incrementAndGet();
        }
    }
}
