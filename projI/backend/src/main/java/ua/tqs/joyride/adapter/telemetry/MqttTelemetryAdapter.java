package ua.tqs.joyride.adapter.telemetry;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;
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

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import ua.tqs.joyride.config.TelemetryProperties;
import ua.tqs.joyride.service.telemetry.TelemetryPort;
import ua.tqs.joyride.service.telemetry.TelemetryService;

/**
 * The telemetry adapter (SCRUM-264): subscribes to the fleet simulator's telemetry and events on the MQTT broker
 * (RabbitMQ) and hands them to the {@link TelemetryPort}. Started with the application, after the services, when
 * {@code joyride.telemetry.enabled} is true.
 *
 * <ul>
 * <li>QoS 1 and a persistent session (same client id, no clean session): the broker keeps the events that arrive
 * while the backend is down. Repeated messages are harmless: the port ignores what is not newer.</li>
 * <li>The application starts even when the broker is down: the first connection is tried again every
 * {@code reconnect-interval}, and Paho reconnects by itself after that.</li>
 * <li>A message is never allowed to break the connection: one that breaks the contract, or that cannot be recorded,
 * is logged, counted and dropped.</li>
 * </ul>
 */
public class MqttTelemetryAdapter implements SmartLifecycle, MqttCallbackExtended {

    private static final Logger log = LoggerFactory.getLogger(MqttTelemetryAdapter.class);
    private static final int QOS = 1;

    private final TelemetryProperties properties;
    private final SimulatorMessages messages;
    private final TelemetryPort port;
    private final MeterRegistry meters;
    private final Clock clock;
    private final ScheduledExecutorService retries = Executors.newSingleThreadScheduledExecutor(
            Thread.ofVirtual().name("telemetry-connect").factory());

    private MqttAsyncClient client;
    private volatile boolean running;
    /** When the last message arrived, or the connection was made if none has since. */
    private volatile Instant lastActivityAt;

    public MqttTelemetryAdapter(TelemetryProperties properties, SimulatorMessages messages, TelemetryPort port,
            MeterRegistry meters, Clock clock) {
        this.properties = properties;
        this.messages = messages;
        this.port = port;
        this.meters = meters;
        this.clock = clock;
    }

    @Override
    public synchronized void start() {
        try {
            client = new MqttAsyncClient(properties.brokerUrl(), properties.clientId(), new MemoryPersistence());
        } catch (MqttException e) {
            throw new IllegalStateException("joyride.telemetry.broker-url is not a valid MQTT address", e);
        }
        client.setCallback(this);
        running = true;
        connect();
    }

    @Override
    public synchronized void stop() {
        running = false;
        retries.shutdownNow();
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

    /** When the last message arrived, or the connection was made if none has since; empty before the first. */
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
        lastActivityAt = clock.instant();
        log.info("Connected to the message broker{}", reconnect ? " again" : "");
        String[] topics = messages.subscriptions();
        int[] qos = new int[topics.length];
        Arrays.fill(qos, QOS);
        try {
            client.subscribe(topics, qos, null, new IMqttActionListener() {
                @Override
                public void onSuccess(IMqttToken token) {
                    log.info("Subscribed to the fleet's telemetry and events");
                }

                @Override
                public void onFailure(IMqttToken token, Throwable cause) {
                    log.error("Could not subscribe to the fleet's telemetry: no vehicle will be updated");
                }
            });
        } catch (MqttException e) {
            log.error("Could not subscribe to the fleet's telemetry (reason code {})", e.getReasonCode());
        }
    }

    @Override
    public void connectionLost(Throwable cause) {
        log.warn("Connection to the message broker lost; reconnecting");
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) {
        lastActivityAt = clock.instant();
        handle(topic, message.getPayload());
    }

    @Override
    public void deliveryComplete(IMqttDeliveryToken token) {
        // the backend publishes nothing
    }

    /** Reads one message and hands it to the port; never throws, so the connection survives any message. */
    void handle(String topic, byte[] payload) {
        Optional<String> kind = messages.kindOf(topic);
        if (kind.isEmpty()) {
            count("unknown", "invalid");
            log.warn("Telemetry message on unexpected topic {} dropped", printable(topic));
            return;
        }
        String metricKind = SimulatorMessages.TELEMETRY.equals(kind.get()) ? "reading" : "fault_event";
        try {
            if (SimulatorMessages.TELEMETRY.equals(kind.get())) {
                port.record(messages.reading(topic, payload));
            } else if (messages.faultEvent(topic, payload).map(port::record).isEmpty()) {
                count(metricKind, "ignored");
            }
        } catch (InvalidTelemetryMessageException e) {
            count(metricKind, "invalid");
            log.warn("Telemetry message on {} dropped: {}", printable(topic), e.getMessage());
        } catch (RuntimeException e) {
            count(metricKind, "failed");
            log.error("Telemetry message on {} could not be recorded", printable(topic), e);
        }
    }

    private void count(String kind, String outcome) {
        Counter.builder(TelemetryService.MESSAGES_METRIC)
                .description("Telemetry messages received, by kind and outcome")
                .tag("kind", kind)
                .tag("outcome", outcome)
                .register(meters)
                .increment();
    }

    /** A topic comes from outside: only its safe characters, and not too many, go into a log line. */
    private static String printable(String topic) {
        String safe = topic.replaceAll("[^A-Za-z0-9/_+#-]", "?");
        return safe.length() > 160 ? safe.substring(0, 160) : safe;
    }
}
