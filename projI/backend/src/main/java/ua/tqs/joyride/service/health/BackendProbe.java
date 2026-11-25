package ua.tqs.joyride.service.health;

import org.springframework.stereotype.Component;

/**
 * The backend itself (SCRUM-46): if it runs this check, it is up. When it is down the admin's page cannot reach it,
 * and the web UI says so.
 */
@Component
public class BackendProbe implements ComponentProbe {

    @Override
    public SystemComponent component() {
        return SystemComponent.BACKEND;
    }

    @Override
    public void probe() {
        // Answering is the check
    }
}
