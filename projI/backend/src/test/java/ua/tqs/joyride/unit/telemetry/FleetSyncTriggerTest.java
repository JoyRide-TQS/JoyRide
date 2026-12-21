package ua.tqs.joyride.unit.telemetry;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ua.tqs.joyride.service.telemetry.FleetSyncService;
import ua.tqs.joyride.service.telemetry.FleetSyncTrigger;

/**
 * SCRUM-429, SCRUM-432: a vehicle registered or edited reaches the fleet simulator at once, after the commit; and a
 * simulator that starts gets the fleet at once.
 */
@ExtendWith(MockitoExtension.class)
class FleetSyncTriggerTest {

    @Mock
    private FleetSyncService fleet;
    @Mock
    private TaskScheduler scheduler;

    private FleetSyncTrigger trigger;

    @BeforeEach
    void setUp() {
        trigger = new FleetSyncTrigger(fleet, scheduler);
    }

    @AfterEach
    void clearTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void outsideATransactionSyncsAtOnceOnTheScheduler() {
        trigger.syncAfterCommit();

        runScheduledTask();
        verify(fleet).sync();
    }

    @Test
    void inATransactionSyncsOnlyAfterTheCommit() {
        TransactionSynchronizationManager.initSynchronization();

        trigger.syncAfterCommit();

        verify(scheduler, never()).schedule(any(Runnable.class), any(Instant.class));
        List<TransactionSynchronization> registered = TransactionSynchronizationManager.getSynchronizations();
        registered.forEach(TransactionSynchronization::afterCommit);
        runScheduledTask();
        verify(fleet).sync();
    }

    @Test
    void syncSoonSyncsOnTheSchedulerEvenInATransaction() {
        TransactionSynchronizationManager.initSynchronization();

        trigger.syncSoon();

        runScheduledTask();
        verify(fleet).sync();
    }

    @Test
    void aRolledBackChangeSyncsNothing() {
        TransactionSynchronizationManager.initSynchronization();

        trigger.syncAfterCommit();
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(scheduler, never()).schedule(any(Runnable.class), any(Instant.class));
    }

    private void runScheduledTask() {
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(task.capture(), any(Instant.class));
        task.getValue().run();
    }
}
