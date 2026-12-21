package ua.tqs.joyride.simulator.mqtt;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Random;

import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import tools.jackson.databind.json.JsonMapper;

import ua.tqs.joyride.simulator.fleet.Fleet;
import ua.tqs.joyride.simulator.fleet.Settings;

/**
 * SCRUM-432: a simulator with no vehicles has no readings to publish, so it says hello on every tick; otherwise the
 * platform would take its silence for a simulator that is down. The ticks are run by hand, with no broker.
 */
class MqttFleetLinkHelloTest {

    private static final String HELLO = "fleet/joyride/simulator/hello";
    private static final String FLEET = "fleet/joyride/simulator/fleet";
    private static final String TELEMETRY = "fleet/joyride/vehicles/RT-TUK-01/telemetry";

    private final MqttAsyncClient client = mock(MqttAsyncClient.class);
    private MqttFleetLink link;

    @BeforeEach
    void start() {
        when(client.isConnected()).thenReturn(true);
        link = new MqttFleetLink("tcp://localhost:1883", "simulator", null, null,
                new FleetMessages(JsonMapper.builder().build(), "joyride"),
                new Fleet(new Settings(15, 1, 2, 0, Duration.ofMinutes(10), 25), new Random(1)),
                Clock.fixed(Instant.parse("2026-12-17T11:00:00Z"), ZoneOffset.UTC), Duration.ofHours(1),
                Duration.ofHours(1)) {
            @Override
            protected MqttAsyncClient newClient() {
                return client;
            }
        };
        link.start();
    }

    @AfterEach
    void stop() throws MqttException {
        when(client.isConnected()).thenReturn(false);
        link.stop();
    }

    @Test
    void withNoVehiclesItSaysHelloOnEveryTick() throws MqttException {
        subscriptionsGranted();
        verifyHellos(1);

        link.tick();
        link.tick();

        verifyHellos(3);
    }

    @Test
    void withAVehicleItReportsItInstead() throws MqttException {
        subscriptionsGranted();
        link.handle(FLEET, """
                {"schemaVersion": "1.1.0", "messageId": "c3a1f8d0-6a24-4f67-b1d2-9e3e4a5b6c03", "type": "fleet",
                    "timestamp": "2026-12-17T11:00:00Z", "fleetId": "joyride", "data": {"vehicles": [
                        {"vehicleId": "RT-TUK-01", "hub": {"id": "hub-ria", "lat": 40.6411, "lon": -8.6536}}]}}
                """.getBytes(StandardCharsets.UTF_8));

        link.tick();

        verifyHellos(1);
        verify(client).publish(eq(TELEMETRY), any(byte[].class), anyInt(), anyBoolean());
    }

    /** The backend answers hello with the fleet, which would be lost. */
    @Test
    void itSaysNothingBeforeItIsSubscribed() throws MqttException {
        link.connectComplete(false, "tcp://localhost:1883");

        link.tick();

        verify(client, never()).publish(eq(HELLO), any(byte[].class), anyInt(), anyBoolean());
    }

    @Test
    void itSaysNothingOnANewConnectionUntilItSubscribesAgain() throws MqttException {
        subscriptionsGranted();
        link.connectionLost(new MqttException(MqttException.REASON_CODE_CONNECTION_LOST));
        link.connectComplete(true, "tcp://localhost:1883");

        link.tick();

        verifyHellos(1);
    }

    private void subscriptionsGranted() throws MqttException {
        link.connectComplete(false, "tcp://localhost:1883");
        ArgumentCaptor<IMqttActionListener> listener = ArgumentCaptor.forClass(IMqttActionListener.class);
        verify(client).subscribe(any(String[].class), any(int[].class), any(), listener.capture());
        IMqttToken token = mock(IMqttToken.class);
        when(token.getGrantedQos()).thenReturn(new int[] {1, 1});
        listener.getValue().onSuccess(token);
    }

    private void verifyHellos(int expected) throws MqttException {
        verify(client, times(expected)).publish(eq(HELLO), any(byte[].class), anyInt(), anyBoolean());
    }
}
