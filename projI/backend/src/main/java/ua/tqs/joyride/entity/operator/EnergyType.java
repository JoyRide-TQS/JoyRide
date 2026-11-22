package ua.tqs.joyride.entity.operator;

/**
 * What powers a vehicle (SCRUM-52), with the name the web UI shows for each. The values must match the CHECK
 * constraint on {@code vehicle.energy_type}.
 */
public enum EnergyType {
    ELECTRIC("Electric"),
    DIESEL("Diesel"),
    PETROL("Petrol"),
    HYBRID("Hybrid");

    private final String label;

    EnergyType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
