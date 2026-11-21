package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;
import java.util.UUID;

import ua.tqs.joyride.entity.operator.Hub;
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
        UUID hubId,
        VehicleState state,
        BigDecimal energyLevel,
        boolean repairable) {

    public static VehicleResponse from(Vehicle vehicle) {
        Hub hub = vehicle.getHub();
        VehicleType type = vehicle.getType();
        return new VehicleResponse(vehicle.getId(), vehicle.getCode(), type == null ? null : type.getType(),
                hub == null ? null : hub.getId(), vehicle.getStatus().getStatus(), vehicle.getEnergyLevel(),
                vehicle.isRepairable());
    }
}
