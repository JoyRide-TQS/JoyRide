package ua.tqs.joyride.simulator.fleet;

import java.time.Duration;

/**
 * How the vehicles behave.
 *
 * @param rideSpeedKmh how fast a vehicle rides, more than 0
 * @param drainPercentPerMinute energy used per minute while riding, 0 or more
 * @param chargePercentPerMinute energy gained per minute while parked at its hub, for an electric or hybrid vehicle
 * @param faultProbability the chance per tick that a vehicle without a fault gets one, 0 to 1
 * @param faultDuration how long a fault lasts before it goes away by itself
 * @param hubRadiusMetres how close to its hub a vehicle must be to be at the hub
 */
public record Settings(double rideSpeedKmh, double drainPercentPerMinute, double chargePercentPerMinute,
        double faultProbability, Duration faultDuration, double hubRadiusMetres) {

    public Settings {
        if (!(rideSpeedKmh > 0)) {
            throw new IllegalArgumentException("The ride speed must be more than 0 km/h");
        }
        if (drainPercentPerMinute < 0 || chargePercentPerMinute < 0) {
            throw new IllegalArgumentException("Drain and charge rates must be 0 or more");
        }
        if (faultProbability < 0 || faultProbability > 1) {
            throw new IllegalArgumentException("The fault probability must be from 0 to 1");
        }
        if (faultDuration == null || faultDuration.isNegative() || faultDuration.isZero()) {
            throw new IllegalArgumentException("The fault duration must be positive");
        }
        if (hubRadiusMetres < 0) {
            throw new IllegalArgumentException("The hub radius must be 0 or more");
        }
    }

    /** Metres per second. */
    double rideSpeedMetresPerSecond() {
        return rideSpeedKmh / 3.6;
    }
}
