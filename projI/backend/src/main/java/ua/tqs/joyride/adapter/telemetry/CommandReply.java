package ua.tqs.joyride.adapter.telemetry;

import java.util.UUID;

/**
 * The simulator's reply to a command (SCRUM-429), as read from {@code .../responses}.
 *
 * @param vehicleId the vehicle's code
 * @param commandId the command it answers
 * @param command its name: {@code lock}, {@code unlock} or {@code ping}
 * @param status {@code COMPLETED}, {@code REJECTED} or {@code FAILED}
 * @param reason why it did not complete, e.g. {@code NOT_AT_HUB}; null when it did
 */
public record CommandReply(String vehicleId, UUID commandId, String command, String status, String reason) {

    public boolean completed() {
        return "COMPLETED".equals(status);
    }
}
