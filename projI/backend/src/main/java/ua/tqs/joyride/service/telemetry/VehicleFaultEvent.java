package ua.tqs.joyride.service.telemetry;

import java.time.Instant;
import java.util.Objects;

import ua.tqs.joyride.entity.operator.FaultSeverity;

/**
 * The moment a vehicle's fault appeared or went away, as any telemetry source reports it (SCRUM-264).
 *
 * @param vehicleCode the vehicle's code on the platform
 * @param at when it happened
 * @param faultCode the fault concerned, e.g. FLAT_TIRE
 * @param severity how serious it is, or null when the source does not say
 * @param change whether it appeared or went away
 */
public record VehicleFaultEvent(String vehicleCode, Instant at, String faultCode, FaultSeverity severity,
        FaultChange change) {

    public VehicleFaultEvent {
        Objects.requireNonNull(vehicleCode, "vehicleCode");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(faultCode, "faultCode");
        Objects.requireNonNull(change, "change");
    }
}
