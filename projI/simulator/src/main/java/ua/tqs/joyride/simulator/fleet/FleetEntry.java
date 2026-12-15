package ua.tqs.joyride.simulator.fleet;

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
 */
public record FleetEntry(String vehicleId, String energyType, Double batteryPercent, GeoPoint position, Hub hub,
        String faultCode) {
}
