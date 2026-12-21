package ua.tqs.joyride.simulator.fleet;

/** What a vehicle is doing. */
public enum Mode {
    /** Locked and still, at a hub or where it was locked. */
    PARKED,
    /** Unlocked and moving along its route. */
    RIDING,
    /** Unlocked and still, waiting for the platform to lock it. */
    WAITING
}
