package ua.tqs.joyride.service.admin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Undoes changes made in Keycloak when the database transaction they belong to rolls back, so that a failed admin
 * action leaves neither half (SCRUM-48: "nothing is created"). Keycloak is not part of the transaction: its changes
 * are made after the database checks and undone here if the transaction fails afterwards.
 */
public final class RollbackActions {

    private static final Logger LOG = LoggerFactory.getLogger(RollbackActions.class);

    private RollbackActions() {
    }

    /** Runs {@code undo} if the current transaction rolls back; does nothing outside a transaction. */
    public static void onRollback(String description, Runnable undo) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_ROLLED_BACK) {
                    return;
                }
                try {
                    undo.run();
                } catch (RuntimeException e) {
                    LOG.error("Could not undo in Keycloak after a rollback: {}", description, e);
                }
            }
        });
    }
}
