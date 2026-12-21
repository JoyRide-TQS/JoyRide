package ua.tqs.joyride.simulator.mqtt;

/** A message that breaks the contract: it is logged and dropped, never answered. */
public class InvalidMessageException extends RuntimeException {

    public InvalidMessageException(String message) {
        super(message);
    }
}
