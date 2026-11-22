package ua.tqs.joyride.entity.operator;

/**
 * The kinds of vehicle on the platform, with the name the web UI shows for each. The values must match the rows of
 * the {@code type} table.
 */
public enum VehicleCategory {
    MOLICEIRO("Moliceiro"),
    TUKTUK("Tuk-tuk"),
    KART("Kart"),
    TOURIST_TRAIN("Tourist train");

    private final String label;

    VehicleCategory(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
