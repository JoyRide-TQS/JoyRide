package ua.tqs.joyride.service.telemetry;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * One reading of a vehicle's state, as any telemetry source reports it (SCRUM-264). It replaces the previous one.
 *
 * @param vehicleCode the vehicle's code on the platform
 * @param at when the vehicle took the reading
 * @param energyLevel battery or tank level, in percent (0 to 100)
 * @param locked whether the vehicle is locked
 * @param latitude where it is, or null with {@code longitude} when unknown
 * @param longitude where it is, or null with {@code latitude} when unknown
 * @param faultCode its current fault, or null when it has none
 */
public record VehicleReading(String vehicleCode, Instant at, BigDecimal energyLevel, boolean locked,
        BigDecimal latitude, BigDecimal longitude, String faultCode) {

    public VehicleReading {
        Objects.requireNonNull(vehicleCode, "vehicleCode");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(energyLevel, "energyLevel");
        if ((latitude == null) != (longitude == null)) {
            throw new IllegalArgumentException("A position needs both a latitude and a longitude");
        }
    }

    public boolean hasPosition() {
        return latitude != null;
    }
}
