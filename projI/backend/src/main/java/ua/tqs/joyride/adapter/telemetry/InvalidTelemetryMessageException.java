package ua.tqs.joyride.adapter.telemetry;

/** A message that breaks the simulator's contract (SCRUM-264); it is dropped. The message never holds the payload. */
public class InvalidTelemetryMessageException extends RuntimeException {

    public InvalidTelemetryMessageException(String reason) {
        super(reason);
    }
}
