package ua.tqs.joyride.service.health;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The health of the whole platform at one check (SCRUM-46): its overall status (the worst of its components') and each
 * component's, in the order of {@link SystemComponent}.
 */
public record SystemHealth(ComponentStatus status, Instant checkedAt, List<ComponentHealth> components) {

    public SystemHealth {
        components = List.copyOf(components);
    }

    public Optional<ComponentHealth> of(SystemComponent component) {
        return components.stream().filter(health -> health.component() == component).findFirst();
    }
}
