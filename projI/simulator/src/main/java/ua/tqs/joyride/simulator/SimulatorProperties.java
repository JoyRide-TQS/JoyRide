package ua.tqs.joyride.simulator;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The simulator's settings, under {@code simulator} (environment: {@code SIMULATOR_...}). The broker's password comes
 * from the environment; it is never committed.
 *
 * @param mqtt the broker
 * @param fleetId the fleet, equal to the backend's {@code joyride.telemetry.fleet-id}
 * @param tick how often every vehicle moves on and reports (default 10 s)
 * @param rideSpeedKmh how fast a vehicle rides (default 15 km/h)
 * @param drainPercentPerMinute energy used per minute while riding (default 1 %)
 * @param chargePercentPerMinute energy gained per minute while parked at its hub, electric or hybrid (default 2)
 * @param faultProbability the chance per tick of a random fault (default 0: none)
 * @param faultDuration how long a fault lasts (default 10 min)
 * @param hubRadiusMetres how close to its hub a vehicle is at the hub (default 25 m)
 * @param seed the random seed; the same seed gives the same faults (default: a new one each run)
 */
@ConfigurationProperties(prefix = "simulator")
public record SimulatorProperties(Mqtt mqtt, String fleetId, Duration tick, Double rideSpeedKmh,
        Double drainPercentPerMinute, Double chargePercentPerMinute, Double faultProbability, Duration faultDuration,
        Double hubRadiusMetres, Long seed) {

    public SimulatorProperties {
        mqtt = mqtt == null ? new Mqtt(null, null, null, null, null, null) : mqtt;
        fleetId = fleetId == null ? "joyride" : fleetId;
        tick = tick == null ? Duration.ofSeconds(10) : tick;
        rideSpeedKmh = rideSpeedKmh == null ? 15.0 : rideSpeedKmh;
        drainPercentPerMinute = drainPercentPerMinute == null ? 1.0 : drainPercentPerMinute;
        chargePercentPerMinute = chargePercentPerMinute == null ? 2.0 : chargePercentPerMinute;
        faultProbability = faultProbability == null ? 0.0 : faultProbability;
        faultDuration = faultDuration == null ? Duration.ofMinutes(10) : faultDuration;
        hubRadiusMetres = hubRadiusMetres == null ? 25.0 : hubRadiusMetres;
    }

    /**
     * @param host the broker's host (default localhost)
     * @param port its MQTT port (default 1883)
     * @param username the broker user
     * @param password that user's password
     * @param clientId the simulator's client id, unique on the broker (default joyride-simulator)
     * @param reconnectInterval how long to wait before trying the first connection again (default 5 s)
     */
    public record Mqtt(String host, Integer port, String username, String password, String clientId,
            Duration reconnectInterval) {

        public Mqtt {
            host = host == null ? "localhost" : host;
            port = port == null ? 1883 : port;
            clientId = clientId == null ? "joyride-simulator" : clientId;
            reconnectInterval = reconnectInterval == null ? Duration.ofSeconds(5) : reconnectInterval;
        }

        public String brokerUrl() {
            return "tcp://" + host + ":" + port;
        }

        /** Never prints the password. */
        @Override
        public String toString() {
            return "Mqtt[host=" + host + ", port=" + port + ", username=" + username + ", clientId=" + clientId + "]";
        }
    }
}
