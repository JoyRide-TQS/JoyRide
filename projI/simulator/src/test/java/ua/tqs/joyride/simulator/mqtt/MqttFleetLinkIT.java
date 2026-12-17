package ua.tqs.joyride.simulator.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.simulator.fleet.Fleet;
import ua.tqs.joyride.simulator.fleet.GeoPoint;
import ua.tqs.joyride.simulator.fleet.Settings;

/**
 * SCRUM-432: the simulator against a real broker, RabbitMQ with its MQTT plugin and JoyRide's configuration
 * (projI/rabbitmq). A test client stands for the backend: it gets the hello, gives the fleet, reads the telemetry and
 * sends the commands. Vehicles ride fast (1800 km/h, 100 m a tick) so a route takes seconds.
 */
@Testcontainers
class MqttFleetLinkIT {

    private static final String USER = "joyride-test";
    private static final String PASSWORD = "test-only-password";
    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final GeoPoint HUB = new GeoPoint(40.6411, -8.6536);
    /** About 1 km north of the hub, then 1 km east of that. */
    private static final GeoPoint STOP_1 = new GeoPoint(40.6501, -8.6536);
    private static final GeoPoint STOP_2 = new GeoPoint(40.6501, -8.6418);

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

    private final JsonMapper json = JsonMapper.builder().build();
    private final List<Received> received = new CopyOnWriteArrayList<>();
    private MqttClient backend;
    private MqttFleetLink simulator;

    private record Received(String topic, JsonNode message) {
    }

    @BeforeEach
    void start() throws MqttException {
        backend = new MqttClient(brokerUrl(), "backend-" + System.nanoTime(), new MemoryPersistence());
        MqttConnectOptions options = new MqttConnectOptions();
        options.setUserName(USER);
        options.setPassword(PASSWORD.toCharArray());
        backend.connect(options);
        backend.subscribe(new String[] {"fleet/joyride/simulator/hello", "fleet/joyride/vehicles/+/telemetry",
            "fleet/joyride/vehicles/+/responses"}, new int[] {1, 1, 1},
                null);
        backend.setCallback(new org.eclipse.paho.client.mqttv3.MqttCallback() {
            @Override
            public void connectionLost(Throwable cause) {
                // the test fails on its own waits
            }

            @Override
            public void messageArrived(String topic, org.eclipse.paho.client.mqttv3.MqttMessage message) {
                received.add(new Received(topic, json.readTree(message.getPayload())));
            }

            @Override
            public void deliveryComplete(org.eclipse.paho.client.mqttv3.IMqttDeliveryToken token) {
                // nothing waits for it
            }
        });

        simulator = new MqttFleetLink(brokerUrl(), "simulator-" + System.nanoTime(), USER, PASSWORD,
                new FleetMessages(json, "joyride"),
                new Fleet(new Settings(1800, 1, 0, 0, Duration.ofMinutes(10), 25), new Random(1)),
                Clock.systemUTC(), Duration.ofMillis(200), Duration.ofMillis(500));
        simulator.start();
    }

    @AfterEach
    void stop() throws MqttException {
        simulator.stop();
        backend.disconnect();
        backend.close();
    }

    @Test
    void saysHelloAndSimulatesTheFleetItIsGiven() throws MqttException {
        await().atMost(WAIT).until(() -> topics().contains("fleet/joyride/simulator/hello"));

        giveTheFleet();

        JsonNode parked = await().atMost(WAIT).until(() -> lastReading("RT-TUK-01"), reading -> reading != null);
        assertThat(parked.get("lockState").stringValue()).isEqualTo("locked");
        assertThat(parked.get("hubId").stringValue()).isEqualTo("hub-ria");
        assertThat(parked.get("batteryPercent").doubleValue()).isEqualTo(80.0);
    }

    /** With no vehicles there are no readings: the hello, on every tick, shows the platform it is working. */
    @Test
    void keepsSayingHelloUntilItHasAVehicle() throws MqttException {
        await().atMost(WAIT).until(() -> hellos() >= 3);

        giveTheFleet();

        await().atMost(WAIT).until(() -> lastReading("RT-TUK-01"), reading -> reading != null);
        long hellosWithAVehicle = hellos();
        int readings = readings("RT-TUK-01").size();
        await().atMost(WAIT).until(() -> readings("RT-TUK-01").size() >= readings + 3);
        assertThat(hellos()).isEqualTo(hellosWithAVehicle);
    }

    /** Every vehicle of a large fleet reports on every tick: none is dropped for too many messages in flight. */
    @Test
    void everyVehicleOfALargeFleetReports() throws MqttException {
        await().atMost(WAIT).until(() -> topics().contains("fleet/joyride/simulator/hello"));
        StringBuilder vehicles = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            vehicles.append(i == 0 ? "" : ", ").append("{\"vehicleId\": \"VEH-").append(i).append("\", \"hub\": {\"id\":"
                    + " \"hub-ria\", \"lat\": ").append(HUB.lat()).append(", \"lon\": ").append(HUB.lon()).append("}}");
        }

        publish("fleet/joyride/simulator/fleet", "{\"schemaVersion\": \"1.1.0\", \"messageId\": \"" + UUID.randomUUID()
                + "\", \"type\": \"fleet\", \"timestamp\": \"2026-12-15T17:00:00Z\", \"fleetId\": \"joyride\","
                + " \"data\": {\"vehicles\": [" + vehicles + "]}}");

        // One tick's readings share its timestamp. The fleet is added between two ticks, so every tick after that
        // carries all 60; the last one seen may still be arriving
        await().atMost(WAIT).until(() -> readingsByTick().size() > 6);
        List<Long> ticks = readingsByTick().values().stream().toList();
        assertThat(ticks.subList(0, ticks.size() - 1)).containsOnly(60L);
    }

    /** The trip starts: the vehicle rides its stops in order, then back to its hub, where it waits to be locked. */
    @Test
    void anUnlockedVehicleRidesItsRouteAndWaitsAtItsHub() throws MqttException {
        await().atMost(WAIT).until(() -> topics().contains("fleet/joyride/simulator/hello"));
        giveTheFleet();
        await().atMost(WAIT).until(() -> lastReading("RT-TUK-01"), reading -> reading != null);

        String unlockId = command("unlock", ", \"route\": [{\"lat\": " + STOP_1.lat() + ", \"lon\": " + STOP_1.lon()
                + "}, {\"lat\": " + STOP_2.lat() + ", \"lon\": " + STOP_2.lon() + "}]");

        assertThat(await().atMost(WAIT).until(() -> response(unlockId), reply -> reply != null).get("status")
                .stringValue()).isEqualTo("COMPLETED");
        await().atMost(WAIT).until(() -> readings("RT-TUK-01").stream().anyMatch(reading ->
                position(reading).metresTo(STOP_2) < 60 && "unlocked".equals(reading.get("lockState").stringValue())
                        && reading.get("hubId").isNull()));
        JsonNode back = await().atMost(WAIT).until(() -> lastReading("RT-TUK-01"),
                reading -> !reading.get("hubId").isNull());
        assertThat(back.get("lockState").stringValue()).isEqualTo("unlocked");
        assertThat(position(back)).isEqualTo(HUB);

        String lockId = command("lock", "");
        assertThat(await().atMost(WAIT).until(() -> response(lockId), reply -> reply != null).get("status")
                .stringValue()).isEqualTo("COMPLETED");
        await().atMost(WAIT).until(() -> "locked".equals(lastReading("RT-TUK-01").get("lockState").stringValue()));
    }

    /** The trip ends while the vehicle rides: refused, it goes straight back to its hub and locks itself there. */
    @Test
    void aLockWhileRidingIsRefusedAndTheVehicleGoesBack() throws MqttException {
        await().atMost(WAIT).until(() -> topics().contains("fleet/joyride/simulator/hello"));
        giveTheFleet();
        await().atMost(WAIT).until(() -> lastReading("RT-TUK-01"), reading -> reading != null);
        String unlockId = command("unlock", ", \"route\": [{\"lat\": " + STOP_2.lat() + ", \"lon\": " + STOP_2.lon()
                + "}]");
        await().atMost(WAIT).until(() -> response(unlockId), reply -> reply != null);
        await().atMost(WAIT).until(() -> lastReading("RT-TUK-01").get("hubId").isNull());

        String lockId = command("lock", "");

        JsonNode refused = await().atMost(WAIT).until(() -> response(lockId), reply -> reply != null);
        assertThat(refused.get("status").stringValue()).isEqualTo("REJECTED");
        assertThat(refused.get("reason").stringValue()).isEqualTo("NOT_AT_HUB");
        JsonNode back = await().atMost(WAIT).until(() -> lastReading("RT-TUK-01"),
                reading -> !reading.get("hubId").isNull());
        assertThat(readings("RT-TUK-01")).noneMatch(reading -> position(reading).metresTo(STOP_2) < 60);
        assertThat(back.get("lockState").stringValue()).isEqualTo("locked");
        String again = command("lock", "");
        assertThat(await().atMost(WAIT).until(() -> response(again), reply -> reply != null).get("status")
                .stringValue()).as("a lock that comes anyway changes nothing").isEqualTo("COMPLETED");
    }

    @Test
    void aCommandToAVehicleItDoesNotHaveIsRejected() throws MqttException {
        await().atMost(WAIT).until(() -> topics().contains("fleet/joyride/simulator/hello"));

        String id = command("unlock", "");

        assertThat(await().atMost(WAIT).until(() -> response(id), reply -> reply != null).get("reason")
                .stringValue()).isEqualTo("UNKNOWN_VEHICLE");
    }

    /** How many vehicles reported in each tick, by tick, oldest first. */
    private java.util.SortedMap<String, Long> readingsByTick() {
        return received.stream().filter(message -> message.topic().endsWith("/telemetry"))
                .collect(java.util.stream.Collectors.groupingBy(message -> message.message().get("timestamp")
                        .stringValue(), java.util.TreeMap::new, java.util.stream.Collectors.counting()));
    }

    private void giveTheFleet() throws MqttException {
        publish("fleet/joyride/simulator/fleet", "{\"schemaVersion\": \"1.1.0\", \"messageId\": \"" + UUID.randomUUID()
                + "\", \"type\": \"fleet\", \"timestamp\": \"2026-12-15T17:00:00Z\", \"fleetId\": \"joyride\","
                + " \"data\": {\"vehicles\": [{\"vehicleId\": \"RT-TUK-01\", \"energyType\": \"ELECTRIC\","
                + " \"batteryPercent\": 80, \"position\": null, \"hub\": {\"id\": \"hub-ria\", \"lat\": " + HUB.lat()
                + ", \"lon\": " + HUB.lon() + "}, \"faultCode\": null}]}}");
    }

    private String command(String name, String moreData) throws MqttException {
        String commandId = UUID.randomUUID().toString();
        publish("fleet/joyride/vehicles/RT-TUK-01/commands/" + name, "{\"schemaVersion\": \"1.1.0\", \"messageId\": \""
                + UUID.randomUUID() + "\", \"type\": \"command\", \"timestamp\": \"2026-12-15T17:00:00Z\","
                + " \"fleetId\": \"joyride\", \"vehicleId\": \"RT-TUK-01\", \"data\": {\"commandId\": \"" + commandId
                + "\"" + moreData + "}}");
        return commandId;
    }

    private void publish(String topic, String payload) throws MqttException {
        backend.publish(topic, payload.getBytes(StandardCharsets.UTF_8), 1, false);
    }

    private long hellos() {
        return topics().stream().filter("fleet/joyride/simulator/hello"::equals).count();
    }

    private List<String> topics() {
        return received.stream().map(Received::topic).toList();
    }

    private List<JsonNode> readings(String vehicleId) {
        return received.stream().filter(message -> message.topic().equals("fleet/joyride/vehicles/" + vehicleId
                + "/telemetry")).map(message -> message.message().get("data")).toList();
    }

    private JsonNode lastReading(String vehicleId) {
        List<JsonNode> readings = readings(vehicleId);
        return readings.isEmpty() ? null : readings.getLast();
    }

    private JsonNode response(String commandId) {
        return received.stream().filter(message -> message.topic().endsWith("/responses"))
                .map(message -> message.message().get("data"))
                .filter(data -> commandId.equals(data.get("commandId").stringValue()))
                .findFirst().orElse(null);
    }

    private static GeoPoint position(JsonNode reading) {
        return new GeoPoint(reading.get("position").get("lat").doubleValue(),
                reading.get("position").get("lon").doubleValue());
    }

    private static String brokerUrl() {
        return "tcp://" + RABBITMQ.getHost() + ":" + RABBITMQ.getMappedPort(1883);
    }
}
