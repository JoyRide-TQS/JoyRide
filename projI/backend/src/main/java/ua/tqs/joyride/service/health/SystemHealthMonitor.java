package ua.tqs.joyride.service.health;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Checks the system health every {@code joyride.health.check-interval} (SCRUM-46 AC4), whether or not an admin has the
 * page open, so the admins are told when a component goes down (AC5). Off when
 * {@code joyride.health.monitor-enabled=false}, as in the tests, which check when they choose.
 */
@Component
@ConditionalOnProperty(name = "joyride.health.monitor-enabled", havingValue = "true", matchIfMissing = true)
public class SystemHealthMonitor {

    private final SystemHealthService health;

    public SystemHealthMonitor(SystemHealthService health) {
        this.health = health;
    }

    @Scheduled(fixedDelayString = "${joyride.health.check-interval}")
    public void checkComponents() {
        health.check();
    }
}
