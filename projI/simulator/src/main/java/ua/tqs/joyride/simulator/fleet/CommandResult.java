package ua.tqs.joyride.simulator.fleet;

/**
 * The answer to a command: COMPLETED with no reason, or REJECTED with one (NOT_AT_HUB, VEHICLE_FAULT,
 * UNKNOWN_VEHICLE, EXPIRED).
 */
public record CommandResult(String status, String reason) {

    public static final CommandResult COMPLETED = new CommandResult("COMPLETED", null);

    public static CommandResult rejected(String reason) {
        return new CommandResult("REJECTED", reason);
    }
}
