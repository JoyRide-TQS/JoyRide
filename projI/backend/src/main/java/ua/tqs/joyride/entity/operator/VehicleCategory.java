package ua.tqs.joyride.entity.operator;

/**
 * The kinds of vehicle on the platform, with the name the web UI shows for each. The values must match the rows of
 * the {@code type} table.
 */
public enum VehicleCategory {
    MOLICEIRO("Moliceiro", 10),
    TUKTUK("Tuk-tuk", 4),
    KART("Kart", 8),
    TOURIST_TRAIN("Tourist train", 10);

    private final String label;
    private final int maxSeatsPerPerson;

    VehicleCategory(String label, int maxSeatsPerPerson) {
        this.label = label;
        this.maxSeatsPerPerson = maxSeatsPerPerson;
    }

    public String getLabel() {
        return label;
    }

    public int maxSeatsPerPerson() {
        return maxSeatsPerPerson;
    }
}
