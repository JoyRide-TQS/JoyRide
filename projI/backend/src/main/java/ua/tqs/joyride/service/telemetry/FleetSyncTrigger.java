package ua.tqs.joyride.service.telemetry;

import java.time.Instant;

import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Runs {@link FleetSyncService#sync} at once (SCRUM-429, SCRUM-432): when a vehicle is registered or edited, so it
 * gets telemetry within seconds, and when the simulator starts with no vehicles. It runs on the scheduler's thread, so
 * the caller does not wait; after a change, only once it is committed, so a change that rolls back triggers nothing.
 */
@Component
public class FleetSyncTrigger {

    private final FleetSyncService fleet;
    private final TaskScheduler scheduler;

    public FleetSyncTrigger(FleetSyncService fleet, TaskScheduler scheduler) {
        this.fleet = fleet;
        this.scheduler = scheduler;
    }

    /** Syncs the simulator's fleet after the commit; outside a transaction, at once. */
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

    /** Syncs the simulator's fleet now, on the scheduler's thread. */
    public void syncSoon() {
        scheduler.schedule(fleet::sync, Instant.now());
    }
}
