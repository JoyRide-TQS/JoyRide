package ua.tqs.joyride.dto.admin;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.health.ComponentOutage;
import ua.tqs.joyride.service.health.SystemComponent;

/** A time a component was down (SCRUM-46 AC5). */
public record OutageResponse(
        UUID id,
        SystemComponent component,
        @Schema(description = "How the web UI names the component, e.g. \"Database\"")
        String name,
        String reason,
        Instant startedAt,
        @Schema(description = "When it came back; null while it is still down")
        Instant endedAt) {

    public static OutageResponse from(ComponentOutage outage) {
        return new OutageResponse(outage.getId(), outage.getComponent(), outage.getComponent().displayName(),
                outage.getReason(), outage.getStartedAt(), outage.getEndedAt());
    }
}
