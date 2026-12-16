package ua.tqs.joyride.simulator.fleet;

import java.util.List;

/**
 * A vehicle as the platform gives it (SCRUM-432): its last known state and its hub. Values the platform does not know
 * yet are null.
 *
 * @param vehicleId the vehicle's code
 * @param energyType ELECTRIC, HYBRID, DIESEL or PETROL; null if not known
 * @param batteryPercent its last energy level
 * @param position its last position
 * @param hub the hub it is kept at
 * @param faultCode its current fault
 * @param route the stops of its trip in progress, in order (1.2.0); empty when it is on no trip
 */
public record FleetEntry(String vehicleId, String energyType, Double batteryPercent, GeoPoint position, Hub hub,
        String faultCode, List<GeoPoint> route) {

    public FleetEntry {
        route = route == null ? List.of() : List.copyOf(route);
    }

    /** A vehicle on no trip. */
    public FleetEntry(String vehicleId, String energyType, Double batteryPercent, GeoPoint position, Hub hub,
            String faultCode) {
        this(vehicleId, energyType, batteryPercent, position, hub, faultCode, List.of());
    }
}
