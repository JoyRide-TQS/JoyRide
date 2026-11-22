package ua.tqs.joyride.entity.operator;

/**
 * The driving licence a vehicle requires (SCRUM-52): the Portuguese licence classes, plus a boat licence for the
 * moliceiros. The values must match the CHECK constraint on {@code vehicle.licence_category}.
 */
public enum LicenceCategory {
    AM,
    A1,
    A2,
    A,
    B,
    C,
    D,
    BOAT
}
