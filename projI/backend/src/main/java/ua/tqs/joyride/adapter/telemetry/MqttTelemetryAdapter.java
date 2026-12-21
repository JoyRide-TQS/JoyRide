package ua.tqs.joyride.adapter.telemetry;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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

import ua.tqs.joyride.config.TelemetryProperties;
import ua.tqs.joyride.service.telemetry.FleetSyncPort;
import ua.tqs.joyride.service.telemetry.RoutePoint;
import ua.tqs.joyride.service.telemetry.SimulatedVehicle;
import ua.tqs.joyride.service.telemetry.TelemetryPort;
import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters;
import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters.Kind;
import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters.Outcome;
import ua.tqs.joyride.service.telemetry.VehicleCommand;
import ua.tqs.joyride.service.telemetry.VehicleCommandPort;
import ua.tqs.joyride.service.telemetry.VehicleFaultEvent;
import ua.tqs.joyride.service.telemetry.VehicleReading;

/**
 * The telemetry adapter (SCRUM-264): subscribes to the fleet simulator's telemetry and events on the MQTT broker
 * (RabbitMQ) and hands them to the {@link TelemetryPort}. Started with the application, after the services, when
 * {@code joyride.telemetry.enabled} is true. It is also the {@link VehicleCommandPort} (SCRUM-429): it publishes the
 * lock and unlock commands, which expire after {@code command-ttl}, and reads their replies ({@link CommandReplies});
 * and the {@link FleetSyncPort} (SCRUM-432): it publishes the fleet the simulator simulates, and tells the port when
 * the simulator says it started.
 *
 * <ul>
 * <li>QoS 1 and a persistent session (same client id, no clean session): the broker keeps the events that arrive
 * while the backend is stopped. Repeated messages are harmless: the port ignores what is not newer.</li>
 * <li>The application starts even when the broker is down: the first connection is tried again every
 * {@code reconnect-interval}, and Paho reconnects by itself after that. A subscription that fails, or that the broker
 * refuses (SUBACK 0x80), is also tried again every {@code reconnect-interval}.</li>
 * <li>A message is never allowed to break the connection: one that breaks the contract, or that cannot be recorded,
 * is logged, counted and dropped. Recording is tried {@value #RECORD_ATTEMPTS} times, a little apart, to ride out a
 * short failure (a lock timeout, a database restart); after a message fails every attempt, the next ones are tried
 * once until one is recorded, so a long outage does not hold up Paho's thread. Paho acknowledges the message all the same, so one the backend
 * still fails to record is lost, not delivered again: the vehicle's next reading (every 10 s) brings its state and
 * its current fault back, but a fault from a reading has no severity until another event says.</li>
 * </ul>
 */
public class MqttTelemetryAdapter implements SmartLifecycle, MqttCallbackExtended, VehicleCommandPort, FleetSyncPort {

    private static final Logger log = LoggerFactory.getLogger(MqttTelemetryAdapter.class);
    private static final int QOS = 1;
    /** How many times a valid message is handed to the port before it is dropped, and the wait after each failure. */
    static final int RECORD_ATTEMPTS = 3;
    private static final long RECORD_BACKOFF_MILLIS = 100;
    /** The granted QoS of a refused subscription, in MQTT 3.1.1's SUBACK. */
    private static final int REFUSED = 0x80;

    private final TelemetryProperties properties;
    private final SimulatorMessages messages;
    private final TelemetryPort port;
    private final TelemetryMessageCounters counters;
    private final CommandReplies replies;
    private final Clock clock;
    /** Created on each start, so the adapter can be stopped and started again. */
    private volatile ScheduledExecutorService retries;

    private volatile MqttAsyncClient client;
    private volatile boolean running;
    /** Whether the last message the port was given failed every attempt: retries wait until one is recorded. */
    private volatile boolean portFailing;
    /** When the last valid message arrived, or the first connection was made if none has since. */
    private volatile Instant lastActivityAt;

    public MqttTelemetryAdapter(TelemetryProperties properties, SimulatorMessages messages, TelemetryPort port,
            TelemetryMessageCounters counters, CommandReplies replies, Clock clock) {
        this.properties = properties;
        this.messages = messages;
        this.port = port;
        this.counters = counters;
        this.replies = replies;
        this.clock = clock;
    }

    @Override
    public synchronized void start() {
        try {
            client = newClient(properties.brokerUrl(), properties.clientId());
        } catch (MqttException e) {
            throw new IllegalStateException("joyride.telemetry.broker-url is not a valid MQTT address", e);
        }
        client.setCallback(this);
        retries = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("telemetry-connect").factory());
        running = true;
        connect();
    }

    /** The MQTT client; a test can hand over its own. */
    protected MqttAsyncClient newClient(String brokerUrl, String clientId) throws MqttException {
        return new MqttAsyncClient(brokerUrl, clientId, new MemoryPersistence());
    }

    @Override
    public synchronized void stop() {
        running = false;
        if (retries != null) {
            retries.shutdownNow();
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
            log.debug("Telemetry connection closed with reason code {}", e.getReasonCode());
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    public boolean isConnected() {
        return client != null && client.isConnected();
    }

    /**
     * When the last valid message from the simulator arrived, or the first connection was made if none has since;
     * empty before the first connection. Reconnecting to the broker does not count: it says nothing of the simulator.
     */
    public Optional<Instant> lastActivityAt() {
        return Optional.ofNullable(lastActivityAt);
    }

    private void connect() {
        if (!running) {
            return;
        }
        try {
            client.connect(options(), null, new IMqttActionListener() {
                @Override
                public void onSuccess(IMqttToken token) {
                    // connectComplete subscribes
                }

                @Override
                public void onFailure(IMqttToken token, Throwable cause) {
                    retryLater(cause);
                }
            });
        } catch (MqttException e) {
            retryLater(e);
        }
    }

    private void retryLater(Throwable cause) {
        if (!running) {
            return;
        }
        int reasonCode = cause instanceof MqttException mqtt ? mqtt.getReasonCode() : -1;
        log.warn("Message broker unreachable (reason code {}); trying again in {}", reasonCode,
                properties.reconnectInterval());
        retries.schedule(this::connect, properties.reconnectInterval().toMillis(), TimeUnit.MILLISECONDS);
    }

    private MqttConnectOptions options() {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(false);
        options.setAutomaticReconnect(true);
        options.setConnectionTimeout(10);
        options.setKeepAliveInterval(30);
        if (properties.username() != null && !properties.username().isBlank()) {
            options.setUserName(properties.username());
            options.setPassword(properties.password() == null ? new char[0] : properties.password().toCharArray());
        }
        return options;
    }

    @Override
    public void connectComplete(boolean reconnect, String serverUri) {
        if (lastActivityAt == null) {
            lastActivityAt = clock.instant();
        }
        log.info("Connected to the message broker{}", reconnect ? " again" : "");
        subscribe();
    }

    private void subscribe() {
        if (!running || !client.isConnected()) {
            return;
        }
        String[] topics = messages.subscriptions();
        int[] qos = new int[topics.length];
        Arrays.fill(qos, QOS);
        try {
            client.subscribe(topics, qos, null, new IMqttActionListener() {
                @Override
                public void onSuccess(IMqttToken token) {
                    if (Arrays.stream(token.getGrantedQos()).anyMatch(granted -> granted == REFUSED)) {
                        subscribeLater("the broker refused it");
                    } else {
                        log.info("Subscribed to the fleet's telemetry, events, replies to commands and simulator");
                        // A simulator that started before this subscription said hello to no one
                        port.syncFleet();
                    }
                }

                @Override
                public void onFailure(IMqttToken token, Throwable cause) {
                    subscribeLater(reasonOf(cause));
                }
            });
        } catch (MqttException e) {
            subscribeLater(reasonOf(e));
        }
    }

    /** Until it subscribes, no vehicle is updated and the simulator is shown as down once it falls silent. */
    private void subscribeLater(String reason) {
        if (!running) {
            return;
        }
        log.error("Could not subscribe to the fleet's telemetry ({}); trying again in {}", reason,
                properties.reconnectInterval());
        retries.schedule(this::subscribe, properties.reconnectInterval().toMillis(), TimeUnit.MILLISECONDS);
    }

    private static String reasonOf(Throwable cause) {
        return cause instanceof MqttException mqtt ? "reason code " + mqtt.getReasonCode() : "no reason given";
    }

    @Override
    public void connectionLost(Throwable cause) {
        log.warn("Connection to the message broker lost; reconnecting");
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) {
        handle(topic, message.getPayload());
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
        // a command was handed to the broker; its reply arrives on .../responses
    }

    /**
     * Publishes the command (QoS 1, not retained) and does not wait: Paho's thread may be the one calling. If the
     * broker cannot be reached the command is logged and dropped (AC8); a lock the vehicle still needs is sent again
     * when its readings show it (AC6).
     */
    @Override
    public void send(String vehicleCode, VehicleCommand command, List<RoutePoint> route) {
        UUID commandId = UUID.randomUUID();
        String name = SimulatorMessages.commandName(command);
        MqttAsyncClient current = client;
        if (current == null || !current.isConnected()) {
            log.warn("Command {} of vehicle {} not sent: not connected to the message broker", name, vehicleCode);
            return;
        }
        Instant now = clock.instant();
        byte[] payload = messages.command(vehicleCode, UUID.randomUUID(), commandId, now,
                now.plus(properties.commandTtl()), route);
        replies.sent(commandId, vehicleCode, command);
        try {
            current.publish(messages.commandTopic(vehicleCode, command), payload, QOS, false, null,
                    new IMqttActionListener() {
                        @Override
                        public void onSuccess(IMqttToken token) {
                            log.info("Command {} {} sent to vehicle {}", name, commandId, vehicleCode);
                        }

                        @Override
                        public void onFailure(IMqttToken token, Throwable cause) {
                            replies.notSent(commandId);
                            log.warn("Command {} {} of vehicle {} not sent ({})", name, commandId, vehicleCode,
                                    reasonOf(cause));
                        }
                    });
        } catch (MqttException e) {
            replies.notSent(commandId);
            log.warn("Command {} {} of vehicle {} not sent ({})", name, commandId, vehicleCode, reasonOf(e));
        }
    }

    /**
     * Publishes the fleet (QoS 1, not retained) and does not wait. If the broker cannot be reached it is dropped: the
     * fleet is sent again at the next sync.
     */
    @Override
    public boolean publish(List<SimulatedVehicle> fleet) {
        MqttAsyncClient current = client;
        if (current == null || !current.isConnected()) {
            log.debug("Fleet not sent to the simulator: not connected to the message broker");
            return false;
        }
        try {
            current.publish(messages.fleetTopic(), messages.fleet(fleet, UUID.randomUUID(), clock.instant()), QOS,
                    false);
            return true;
        } catch (MqttException e) {
            log.warn("Fleet not sent to the simulator ({})", reasonOf(e));
            return false;
        }
    }

    /**
     * Reads one message and hands it to the port; never throws, so the connection survives any message. Only a message
     * that keeps the contract shows that the simulator is working, even if the port then cannot record it.
     */
    void handle(String topic, byte[] payload) {
        Optional<String> kind = messages.kindOf(topic);
        if (kind.isEmpty()) {
            counters.increment(Kind.UNKNOWN, Outcome.INVALID);
            log.warn("Telemetry message on unexpected topic {} dropped", printable(topic));
            return;
        }
        if (SimulatorMessages.HELLO.equals(kind.get())) {
            handleHello(topic, payload);
            return;
        }
        Kind metricKind = switch (kind.get()) {
            case SimulatorMessages.TELEMETRY -> Kind.READING;
            case SimulatorMessages.RESPONSES -> Kind.COMMAND_RESPONSE;
            default -> Kind.FAULT_EVENT;
        };
        try {
            if (metricKind == Kind.COMMAND_RESPONSE) {
                CommandReply reply = messages.reply(topic, payload);
                lastActivityAt = clock.instant();
                counters.increment(metricKind, replies.received(reply) ? Outcome.APPLIED : Outcome.IGNORED);
            } else if (metricKind == Kind.READING) {
                VehicleReading reading = messages.reading(topic, payload);
                lastActivityAt = clock.instant();
                recordWithRetries(() -> port.record(reading), topic);
            } else {
                Optional<VehicleFaultEvent> event = messages.faultEvent(topic, payload);
                lastActivityAt = clock.instant();
                if (event.isEmpty()) {
                    counters.increment(metricKind, Outcome.IGNORED);
                } else {
                    recordWithRetries(() -> port.record(event.get()), topic);
                }
            }
        } catch (InvalidTelemetryMessageException e) {
            counters.increment(metricKind, Outcome.INVALID);
            log.warn("Telemetry message on {} dropped: {}", printable(topic), e.getMessage());
        } catch (RuntimeException e) {
            counters.increment(metricKind, Outcome.FAILED);
            log.error("Telemetry message on {} could not be recorded", printable(topic), e);
        }
    }

    /** The simulator started: it is given the fleet. Like any valid message, it shows the simulator works. */
    private void handleHello(String topic, byte[] payload) {
        try {
            messages.hello(topic, payload);
            lastActivityAt = clock.instant();
            port.syncFleet();
        } catch (InvalidTelemetryMessageException e) {
            counters.increment(Kind.UNKNOWN, Outcome.INVALID);
            log.warn("Simulator hello dropped: {}", e.getMessage());
        } catch (RuntimeException e) {
            log.error("Simulator hello could not be handled", e);
        }
    }

    /**
     * Hands the message to the port, again after a short wait when it fails (only once while the port keeps failing);
     * throws the last failure.
     */
    private void recordWithRetries(Runnable record, String topic) {
        int attempts = portFailing ? 1 : RECORD_ATTEMPTS;
        for (int attempt = 1; ; attempt++) {
            try {
                record.run();
                portFailing = false;
                return;
            } catch (RuntimeException e) {
                if (attempt == attempts) {
                    portFailing = true;
                    throw e;
                }
                log.warn("Telemetry message on {} not recorded (attempt {} of {}); trying again", printable(topic),
                        attempt, RECORD_ATTEMPTS);
                pause(RECORD_BACKOFF_MILLIS * attempt, e);
            }
        }
    }

    private static void pause(long millis, RuntimeException failure) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw failure;
        }
    }

    /** A topic comes from outside: only its safe characters, and not too many, go into a log line. */
    private static String printable(String topic) {
        String safe = topic.replaceAll("[^A-Za-z0-9/_+#-]", "?");
        return safe.length() > 160 ? safe.substring(0, 160) : safe;
    }
}
