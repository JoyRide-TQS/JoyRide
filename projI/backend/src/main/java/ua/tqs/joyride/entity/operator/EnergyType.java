package ua.tqs.joyride.entity.operator;

/**
 * What powers a vehicle (SCRUM-52). The values must match the CHECK constraint on {@code vehicle.energy_type}.
 */
public enum EnergyType {
    ELECTRIC,
    DIESEL,
    PETROL,
    HYBRID
}
