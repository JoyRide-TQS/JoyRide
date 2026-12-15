package ua.tqs.joyride.simulator.mqtt;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import ua.tqs.joyride.simulator.fleet.CommandResult;
import ua.tqs.joyride.simulator.fleet.Fleet;
import ua.tqs.joyride.simulator.fleet.FaultEvent;
import ua.tqs.joyride.simulator.fleet.Reading;

/**
 * Runs the simulation and links it to the platform through the MQTT broker (RabbitMQ): every {@code tick} it moves the
 * fleet on and publishes each vehicle's reading and the fault events; it answers the commands it receives, and adds
 * the vehicles of the fleet the platform publishes. When it connects it says {@code hello}, so the platform gives it
 * the fleet at once.
 *
 * <p>Everything that touches the {@link Fleet} runs on one thread, in the order it arrives: a command never runs at the
 * same time as a tick. Paho's callbacks only hand work to that thread. QoS 1 everywhere, nothing retained. The broker
 * may be down: the first connection is tried again every {@code reconnectInterval}, and Paho reconnects by itself
 * after that.
 */
public class MqttFleetLink implements SmartLifecycle, MqttCallbackExtended {

    private static final Logger log = LoggerFactory.getLogger(MqttFleetLink.class);
    private static final int QOS = 1;
    /**
     * How many QoS 1 messages may wait for the broker's acknowledgement. Paho's default, 10, is less than one tick's
     * readings: the rest would be dropped. Each tick publishes one reading per vehicle, so this bounds the fleet a tick
     * can carry.
     */
    static final int MAX_IN_FLIGHT = 5_000;

    private final String brokerUrl;
    private final String clientId;
    private final String username;
    private final String password;
    private final FleetMessages messages;
    private final Fleet fleet;
    private final Clock clock;
    private final Duration tick;
    private final Duration reconnectInterval;

    private volatile ScheduledExecutorService simulation;
    private volatile MqttAsyncClient client;
    private volatile boolean running;
    private Instant lastTick;

    @SuppressWarnings("java:S107") // the connection, the fleet and its pace
    public MqttFleetLink(String brokerUrl, String clientId, String username, String password, FleetMessages messages,
            Fleet fleet, Clock clock, Duration tick, Duration reconnectInterval) {
        this.brokerUrl = brokerUrl;
        this.clientId = clientId;
        this.username = username;
        this.password = password;
        this.messages = messages;
        this.fleet = fleet;
        this.clock = clock;
        this.tick = tick;
        this.reconnectInterval = reconnectInterval;
    }

    @Override
    public synchronized void start() {
        try {
            client = new MqttAsyncClient(brokerUrl, clientId, new MemoryPersistence());
        } catch (MqttException e) {
            throw new IllegalStateException("Not a valid MQTT address: " + brokerUrl, e);
        }
        client.setCallback(this);
        simulation = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("simulation").factory());
        running = true;
        lastTick = clock.instant();
        simulation.scheduleAtFixedRate(this::tick, tick.toMillis(), tick.toMillis(), TimeUnit.MILLISECONDS);
        connect();
        log.info("Simulation started, one tick every {}", tick);
    }

    @Override
    public synchronized void stop() {
        running = false;
        if (simulation != null) {
            simulation.shutdownNow();
        }
        if (client == null) {
            return;
        }
        try {
            if (client.isConnected()) {
                client.disconnect().waitForCompletion(TimeUnit.SECONDS.toMillis(5));
            }
            client.close();
        } catch (MqttException e) {
            log.debug("Connection closed with reason code {}", e.getReasonCode());
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    public boolean isConnected() {
        return client != null && client.isConnected();
    }

    private void connect() {
        if (!running) {
            return;
        }
        try {
            client.connect(options(), null, new IMqttActionListener() {
                @Override
                public void onSuccess(IMqttToken token) {
                    // connectComplete subscribes and says hello
                }

                @Override
                public void onFailure(IMqttToken token, Throwable cause) {
                    connectLater(cause);
                }
            });
        } catch (MqttException e) {
            connectLater(e);
        }
    }

    private void connectLater(Throwable cause) {
        if (!running) {
            return;
        }
        log.warn("Message broker unreachable ({}); trying again in {}", reasonOf(cause), reconnectInterval);
        simulation.schedule(this::connect, reconnectInterval.toMillis(), TimeUnit.MILLISECONDS);
    }

    private MqttConnectOptions options() {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(true);
        options.setAutomaticReconnect(true);
        options.setConnectionTimeout(10);
        options.setKeepAliveInterval(30);
        options.setMaxInflight(MAX_IN_FLIGHT);
        if (username != null && !username.isBlank()) {
            options.setUserName(username);
            options.setPassword(password == null ? new char[0] : password.toCharArray());
        }
        return options;
    }

    @Override
    public void connectComplete(boolean reconnect, String serverUri) {
        log.info("Connected to the message broker{}", reconnect ? " again" : "");
        String[] topics = messages.subscriptions();
        int[] qos = new int[topics.length];
        Arrays.fill(qos, QOS);
        try {
            client.subscribe(topics, qos, null, new IMqttActionListener() {
                @Override
                public void onSuccess(IMqttToken token) {
                    log.info("Listening for commands and the fleet on {}", String.join(", ", topics));
                    publish(messages.helloTopic(), messages.hello(clock.instant()));
                }

                @Override
                public void onFailure(IMqttToken token, Throwable cause) {
                    log.error("Could not subscribe ({})", reasonOf(cause));
                }
            });
        } catch (MqttException e) {
            log.error("Could not subscribe ({})", reasonOf(e));
        }
    }

    @Override
    public void connectionLost(Throwable cause) {
        log.warn("Connection to the message broker lost; reconnecting");
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) {
        byte[] payload = message.getPayload();
        ScheduledExecutorService thread = simulation;
        if (thread != null && !thread.isShutdown()) {
            thread.execute(() -> handle(topic, payload));
        }
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
        // nothing waits for a delivery
    }

    /** One message from the platform, on the simulation's thread; never throws. */
    void handle(String topic, byte[] payload) {
        try {
            if (messages.isFleet(topic)) {
                List<String> added = fleet.apply(messages.fleet(payload), clock.instant());
                if (!added.isEmpty()) {
                    log.info("Vehicles added: {} ({} in the fleet)", added, fleet.size());
                }
                return;
            }
            Command command = messages.command(topic, payload);
            if (!List.of("lock", "unlock", "ping", "repair").contains(command.name())) {
                log.warn("Unknown command {} for {} dropped", command.name(), command.vehicleId());
                return;
            }
            Instant now = clock.instant();
            CommandResult result = fleet.command(command.vehicleId(), command.name(), command.route(),
                    command.expiresAt(), now);
            log.info("Command {} {} of {}: {}{}", command.name(), command.commandId(), command.vehicleId(),
                    result.status(), result.reason() == null ? "" : " (" + result.reason() + ")");
            publish(messages.vehicleTopic(command.vehicleId(), "responses"), messages.response(command, result, now));
        } catch (InvalidMessageException e) {
            log.warn("Message on {} dropped: {}", printable(topic), e.getMessage());
        } catch (RuntimeException e) {
            log.error("Message on {} could not be handled", printable(topic), e);
        }
    }

    /** One tick, on the simulation's thread: the fleet moves on and every vehicle reports. */
    void tick() {
        try {
            Instant now = clock.instant();
            Fleet.Tick result = fleet.tick(now, Duration.between(lastTick, now));
            lastTick = now;
            for (FaultEvent event : result.events()) {
                publish(messages.vehicleTopic(event.vehicleId(), "events"), messages.event(event));
            }
            for (Reading reading : result.readings()) {
                publish(messages.vehicleTopic(reading.vehicleId(), "telemetry"), messages.reading(reading));
            }
        } catch (RuntimeException e) {
            log.error("Tick failed", e);
        }
    }

    private void publish(String topic, byte[] payload) {
        MqttAsyncClient current = client;
        if (current == null || !current.isConnected()) {
            return;
        }
        try {
            current.publish(topic, payload, QOS, false);
        } catch (MqttException e) {
            log.warn("Not published on {} ({})", printable(topic), reasonOf(e));
        }
    }

    private static String reasonOf(Throwable cause) {
        return cause instanceof MqttException mqtt ? "reason code " + mqtt.getReasonCode() : "no reason given";
    }

    private static String printable(String topic) {
        String safe = topic.replaceAll("[^A-Za-z0-9/_+#-]", "?");
        return safe.length() > 160 ? safe.substring(0, 160) : safe;
    }
}
