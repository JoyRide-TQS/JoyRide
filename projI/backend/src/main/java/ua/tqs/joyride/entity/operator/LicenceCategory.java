package ua.tqs.joyride.entity.operator;

/**
 * The driving licence a vehicle requires (SCRUM-52): the Portuguese licence classes, in their order, plus a boat
 * licence for the moliceiros, each with what it lets a driver drive. The values must match the CHECK constraint on
 * {@code vehicle.licence_category}.
 */
public enum LicenceCategory {
    AM("AM – mopeds"),
    A1("A1 – light motorcycles"),
    A2("A2 – medium motorcycles"),
    A("A – motorcycles"),
    B("B – cars"),
    C("C – heavy goods vehicles"),
    D("D – passenger vehicles (buses)"),
    BOAT("Boat licence");

    private final String label;

    LicenceCategory(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
