package ua.tqs.joyride.entity.operator;

/**
 * Kinds of vehicle. Each one limits how many seats one person may hold on a trip (BR33), so a single tourist
 * cannot book a whole trip.
 */
public enum VehicleCategory {
    MOLICEIRO(10),
    TUKTUK(4),
    KART(8),
    TOURIST_TRAIN(10);

    private final int maxSeatsPerPerson;

    VehicleCategory(int maxSeatsPerPerson) {
        this.maxSeatsPerPerson = maxSeatsPerPerson;
    }

    /** BR33: the most seats one person may hold on a trip with this kind of vehicle. */
    public int maxSeatsPerPerson() {
        return maxSeatsPerPerson;
    }
}
