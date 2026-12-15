package ua.tqs.joyride.service.telemetry;

import java.time.Instant;

import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Runs {@link FleetScenarioService#sync} as soon as a vehicle is registered or edited (SCRUM-429), so a new vehicle
 * gets telemetry within seconds rather than at the next scheduled run. The sync runs once the change is committed,
 * on the scheduler's thread: the request does not wait for it, and a change that rolls back triggers nothing.
 */
@Component
public class FleetScenarioTrigger {

    private final FleetScenarioService scenario;
    private final TaskScheduler scheduler;

    public FleetScenarioTrigger(FleetScenarioService scenario, TaskScheduler scheduler) {
        this.scenario = scenario;
        this.scheduler = scheduler;
    }

    /** Syncs the simulator's scenario after the commit; outside a transaction, at once. */
    public void syncAfterCommit() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            syncSoon();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                syncSoon();
            }
        });
    }

    private void syncSoon() {
        scheduler.schedule(scenario::sync, Instant.now());
    }
}
