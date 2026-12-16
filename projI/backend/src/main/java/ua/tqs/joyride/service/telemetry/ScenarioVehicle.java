package ua.tqs.joyride.service.telemetry;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A vehicle as the fleet simulator's scenario needs it (SCRUM-429): its code and last known state, from its telemetry,
 * and the JoyRide hub it is kept at, for one that never reported a position.
 *
 * @param code the vehicle's code, the simulator's vehicle id
 * @param energyLevel the last energy level, in %; null if it never reported one
 * @param latitude the last position; null if it never reported one
 * @param longitude the last position; null if it never reported one
 * @param hub the JoyRide hub it is kept at; null if it has none
 * @param faultCode the current fault; null if it has none
 * @param faultSince when the current fault started; null if it has none
 */
public record ScenarioVehicle(String code, BigDecimal energyLevel, BigDecimal latitude, BigDecimal longitude,
        ScenarioHub hub, String faultCode, Instant faultSince) {

    public boolean hasPosition() {
        return latitude != null && longitude != null;
    }

    /** Whether the simulator can place it at a hub: it has a last position, or its hub has one. */
    public boolean canBePlaced() {
        return hasPosition() || hub != null && hub.hasPosition();
    }

    /**
     * A JoyRide hub.
     *
     * @param id its id
     * @param name its name
     * @param latitude its position; null if it has none
     * @param longitude its position; null if it has none
     */
    public record ScenarioHub(String id, String name, BigDecimal latitude, BigDecimal longitude) {

        public boolean hasPosition() {
            return latitude != null && longitude != null;
        }
    }
}
