package ua.tqs.joyride.unit.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ua.tqs.joyride.service.admin.RollbackActions;

/** Keycloak changes are undone when their transaction rolls back, and only then (SCRUM-48). */
class RollbackActionsTest {

    private final AtomicInteger undone = new AtomicInteger();

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void undoesOnRollback() {
        TransactionSynchronizationManager.initSynchronization();

        RollbackActions.onRollback("test", undone::incrementAndGet);
        complete(TransactionSynchronization.STATUS_ROLLED_BACK);

        assertThat(undone).hasValue(1);
    }

    @Test
    void keepsTheChangesOnCommit() {
        TransactionSynchronizationManager.initSynchronization();

        RollbackActions.onRollback("test", undone::incrementAndGet);
        complete(TransactionSynchronization.STATUS_COMMITTED);

        assertThat(undone).hasValue(0);
    }

    @Test
    void failedUndoIsLoggedNotThrown() {
        TransactionSynchronizationManager.initSynchronization();

        RollbackActions.onRollback("test", () -> {
            throw new IllegalStateException("Keycloak is down");
        });

        assertThatCode(() -> complete(TransactionSynchronization.STATUS_ROLLED_BACK)).doesNotThrowAnyException();
    }

    @Test
    void doesNothingOutsideATransaction() {
        RollbackActions.onRollback("test", undone::incrementAndGet);

        assertThat(TransactionSynchronizationManager.isSynchronizationActive()).isFalse();
        assertThat(undone).hasValue(0);
    }

    private static void complete(int status) {
        TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCompletion(status));
    }
}
