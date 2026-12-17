package ua.tqs.joyride.service.telemetry;

import java.math.BigDecimal;
import java.util.List;

/**
 * A vehicle as the fleet simulator needs it (SCRUM-432): its code and last known state, from its telemetry, and the
 * JoyRide hub it is kept at, where it parks.
 *
 * @param code the vehicle's code, the simulator's vehicle id
 * @param energyType ELECTRIC, HYBRID, DIESEL or PETROL; null if not known
 * @param energyLevel the last energy level, in %; null if it never reported one
 * @param latitude the last position; null if it never reported one
 * @param longitude the last position; null if it never reported one
 * @param hub the JoyRide hub it is kept at; null if it has none
 * @param faultCode the current fault; null if it has none
 * @param route the stops of its trip in progress, in order, so a simulator that restarted during the trip rides on;
 *        empty when it is on no trip
 */
public record SimulatedVehicle(String code, String energyType, BigDecimal energyLevel, BigDecimal latitude,
        BigDecimal longitude, SimulatedHub hub, String faultCode, List<RoutePoint> route) {

    public SimulatedVehicle {
        route = route == null ? List.of() : List.copyOf(route);
    }

    /** A vehicle on no trip. */
    public SimulatedVehicle(String code, String energyType, BigDecimal energyLevel, BigDecimal latitude,
            BigDecimal longitude, SimulatedHub hub, String faultCode) {
        this(code, energyType, energyLevel, latitude, longitude, hub, faultCode, List.of());
    }

    public boolean hasPosition() {
        return latitude != null && longitude != null;
    }

    /** Whether the simulator can place it: it has a last position, or its hub has one. */
    public boolean canBePlaced() {
        return hasPosition() || hub != null && hub.hasPosition();
    }

    /**
     * A JoyRide hub.
     *
     * @param id its id
     * @param latitude its position; null if it has none
     * @param longitude its position; null if it has none
     */
    public record SimulatedHub(String id, BigDecimal latitude, BigDecimal longitude) {

        public boolean hasPosition() {
            return latitude != null && longitude != null;
        }
    }
}
