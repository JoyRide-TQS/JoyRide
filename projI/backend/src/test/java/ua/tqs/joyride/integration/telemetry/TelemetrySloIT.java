package ua.tqs.joyride.integration.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.CountAtBucket;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.persistence.EntityManager;
import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.adapter.telemetry.CommandReplies;
import ua.tqs.joyride.adapter.telemetry.MqttTelemetryAdapter;
import ua.tqs.joyride.adapter.telemetry.SimulatorMessages;
import ua.tqs.joyride.config.TelemetryProperties;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.service.telemetry.FleetSyncTrigger;
import ua.tqs.joyride.service.telemetry.TelemetryMessageCounters;
import ua.tqs.joyride.service.telemetry.TelemetryService;
import ua.tqs.joyride.service.telemetry.VehicleCommands;

/**
 * SLO2 (SCRUM-473): at 10 readings per second, at least 95% of them reach the vehicle's state in under 5 s. The
 * readings go the whole way: a client publishes them as the fleet simulator does, through the real broker (RabbitMQ
 * with the MQTT plugin), the adapter and the telemetry service, to PostgreSQL. The time is the service's
 * {@code joyride.telemetry.delay}, the metric the alert {@code TelemetryDelayHigh} watches. Real commits, so the data
 * is removed after the test.
 */
@DataJpaTest
@Testcontainers
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({TestcontainersConfiguration.class, TelemetrySloIT.RealTime.class})
class TelemetrySloIT {

    private static final String USER = "joyride-test";
    private static final String PASSWORD = "test-only-password";
    private static final String FLEET = "joyride";
    private static final int VEHICLES = 10;
    private static final Duration EVERY = Duration.ofMillis(100);
    private static final int READINGS = 200;
    private static final Duration SLO2 = Duration.ofSeconds(5);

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

    @Autowired
    private TelemetryService telemetry;

    @Autowired
    private MeterRegistry meters;

    @Autowired
    private EntityManager em;

    @Autowired
    private PlatformTransactionManager transactions;

    private final List<UUID> vehicleIds = new ArrayList<>();
    private UUID companyId;
    private MqttTelemetryAdapter adapter;
    private MqttClient simulator;

    @AfterEach
    void stopAndRemoveData() throws MqttException {
        if (adapter != null) {
            adapter.stop();
        }
        if (simulator != null) {
            simulator.disconnect();
            simulator.close();
        }
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            vehicleIds.forEach(id -> em.remove(em.find(Vehicle.class, id)));
            if (companyId != null) {
                em.remove(em.find(Company.class, companyId));
            }
        });
    }

    @Test
    void tenReadingsPerSecondReachTheVehiclesInUnderFiveSeconds() throws Exception {
        String prefix = "SLO-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase() + "-";
        storeVehicles(prefix);
        startAdapterAndSimulator();
        Timer delay = meters.get(TelemetryService.DELAY_METRIC).timer();
        // The adapter subscribes right after connecting: a first reading tells when it listens
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            publish(prefix + "01", Instant.now());
            assertThat(delay.count()).isPositive();
        });
        long before = delay.count();
        CountAtBucket[] bucketsBefore = delay.takeSnapshot().histogramCounts();

        Instant start = Instant.now();
        for (int i = 0; i < READINGS; i++) {
            Instant due = start.plus(EVERY.multipliedBy(i));
            Thread.sleep(Math.max(0, Duration.between(Instant.now(), due).toMillis()));
            publish(prefix + String.format("%02d", i % VEHICLES + 1), Instant.now());
        }

        await().atMost(Duration.ofSeconds(30)).until(() -> delay.count() >= before + READINGS);
        double withinSlo = countWithin(delay.takeSnapshot().histogramCounts()) - countWithin(bucketsBefore);
        assertThat(withinSlo / (delay.count() - before))
                .as("share of the readings stored in under %s", SLO2)
                .isGreaterThanOrEqualTo(0.95);
    }

    private void storeVehicles(String prefix) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            Company company = TestData.company();
            em.persist(company);
            companyId = company.getId();
            for (int i = 1; i <= VEHICLES; i++) {
                Vehicle vehicle = TestData.vehicle(company, null);
                vehicle.setCode(prefix + String.format("%02d", i));
                vehicle.setLastTelemetryAt(null);
                em.persist(vehicle);
                vehicleIds.add(vehicle.getId());
            }
        });
    }

    private void startAdapterAndSimulator() throws MqttException {
        TelemetryProperties properties = new TelemetryProperties(true, brokerUrl(), USER, PASSWORD,
                "joyride-it-slo2", FLEET, Duration.ofMillis(500), null, null);
        adapter = new MqttTelemetryAdapter(properties, new SimulatorMessages(JsonMapper.builder().build(), FLEET),
                telemetry, new TelemetryMessageCounters(new SimpleMeterRegistry()),
                new CommandReplies(new SimpleMeterRegistry(), Duration.ofSeconds(30), Clock.systemUTC()),
                Clock.systemUTC());
        adapter.start();
        await().atMost(Duration.ofSeconds(15)).until(adapter::isConnected);

        simulator = new MqttClient(brokerUrl(), "simulator-" + System.nanoTime(), new MemoryPersistence());
        MqttConnectOptions options = new MqttConnectOptions();
        options.setUserName(USER);
        options.setPassword(PASSWORD.toCharArray());
        simulator.connect(options);
    }

    private void publish(String vehicle, Instant at) throws MqttException {
        String payload = "{\"schemaVersion\": \"1.0.0\", \"messageId\": \"" + UUID.randomUUID() + "\", \"type\": "
                + "\"telemetry\", \"timestamp\": \"" + at + "\", \"fleetId\": \"" + FLEET + "\", \"vehicleId\": \""
                + vehicle + "\", \"data\": {\"batteryPercent\": 64.5, \"lockState\": \"locked\", \"position\": "
                + "{\"lat\": 40.6411, \"lon\": -8.6536}, \"hubId\": null, \"faultCode\": null, \"speedKmh\": 0}}";
        simulator.publish("fleet/" + FLEET + "/vehicles/" + vehicle + "/telemetry",
                payload.getBytes(StandardCharsets.UTF_8), 1, false);
    }

    /** Readings recorded in at most 5 s: the timer has a bucket there (SLO2). */
    private static double countWithin(CountAtBucket[] buckets) {
        return Arrays.stream(buckets)
                .filter(bucket -> bucket.bucket(TimeUnit.NANOSECONDS) == SLO2.toNanos())
                .mapToDouble(CountAtBucket::count)
                .findFirst()
                .orElseThrow(() -> new AssertionError("joyride.telemetry.delay has no 5 s bucket"));
    }

    private static String brokerUrl() {
        return "tcp://" + RABBITMQ.getHost() + ":" + RABBITMQ.getMappedPort(1883);
    }

    /** The telemetry service with the real clock, so the delay is measured, and a registry to read it from. */
    @TestConfiguration(proxyBeanMethods = false)
    @Import({TelemetryService.class, TelemetryMessageCounters.class, VehicleCommands.class})
    static class RealTime {

        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }

        @Bean
        MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }

        @Bean
        FleetSyncTrigger fleetSyncTrigger() {
            return Mockito.mock(FleetSyncTrigger.class);
        }
    }
}
