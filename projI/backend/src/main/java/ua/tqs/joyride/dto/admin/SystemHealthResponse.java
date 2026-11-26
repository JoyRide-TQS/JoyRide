package ua.tqs.joyride.dto.admin;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.service.health.ComponentHealth;
import ua.tqs.joyride.service.health.ComponentStatus;
import ua.tqs.joyride.service.health.SystemComponent;
import ua.tqs.joyride.service.health.SystemHealth;

/** The health of the platform at its last check (SCRUM-46). */
public record SystemHealthResponse(
        @Schema(description = "The worst status of the components")
        ComponentStatus status,
        Instant checkedAt,
        List<Component> components) {

    public static SystemHealthResponse from(SystemHealth health) {
        return new SystemHealthResponse(health.status(), health.checkedAt(),
                health.components().stream().map(Component::from).toList());
    }

    /** One component and what its last check found. */
    public record Component(
            SystemComponent component,
            @Schema(description = "How the web UI names it, e.g. \"Database\"")
            String name,
            ComponentStatus status,
            @Schema(description = "Why it is not UP, e.g. \"Connection refused\"; null when it is UP")
            String reason,
            @Schema(description = "Since when it has this status")
            Instant since,
            @Schema(description = "When it was last checked")
            Instant checkedAt,
            @Schema(description = "How long it took to answer, in milliseconds; null when it could not be checked")
            Long responseTimeMs) {

        static Component from(ComponentHealth health) {
            return new Component(health.component(), health.component().displayName(), health.status(),
                    health.reason(), health.since(), health.checkedAt(), health.responseTimeMs());
        }
    }
}
