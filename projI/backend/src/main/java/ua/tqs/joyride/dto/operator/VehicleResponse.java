package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.FaultSeverity;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleType;

/**
 * A vehicle of the operator's fleet, as returned by the API.
 */
public record VehicleResponse(
        UUID id,
        String code,
        VehicleCategory type,
        EnergyType energyType,
        LicenceCategory licenceCategory,
        Integer seatCapacity,
        String description,
        UUID hubId,
        VehicleState state,
        BigDecimal energyLevel,
        boolean repairable,
        @Schema(description = "When the vehicle last sent telemetry; null if it never did")
        Instant lastTelemetryAt,
        @Schema(description = "Whether the vehicle is locked, from the telemetry; null until it reports")
        Boolean locked,
        @Schema(description = "Where the vehicle is, from the telemetry (WGS84); null until it reports a position",
                example = "40.6411")
        BigDecimal latitude,
        @Schema(description = "Where the vehicle is, from the telemetry (WGS84); null until it reports a position",
                example = "-8.6536")
        BigDecimal longitude,
        @Schema(description = "The vehicle's current fault reported by the telemetry, e.g. FLAT_TIRE; null when it has "
                + "none. Only shown: it does not change the vehicle's state", example = "FLAT_TIRE")
        String faultCode,
        @Schema(description = "How serious the fault is; null when there is no fault or it is not known yet")
        FaultSeverity faultSeverity,
        @Schema(description = "Since when the vehicle has the fault; null when it has none")
        Instant faultSince) {

    public static VehicleResponse from(Vehicle vehicle) {
        Hub hub = vehicle.getHub();
        VehicleType type = vehicle.getType();
        return new VehicleResponse(vehicle.getId(), vehicle.getCode(), type == null ? null : type.getType(),
                vehicle.getEnergyType(), vehicle.getLicenceCategory(), vehicle.getSeatCapacity(),
                vehicle.getDescription(), hub == null ? null : hub.getId(), vehicle.getStatus().getStatus(),
                vehicle.getEnergyLevel(), vehicle.isRepairable(), vehicle.getLastTelemetryAt(), vehicle.getLocked(),
                vehicle.getLatitude(), vehicle.getLongitude(),
                vehicle.getFaultCode(), vehicle.getFaultSeverity(), vehicle.getFaultSince());
    }
}
