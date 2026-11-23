package ua.tqs.joyride.service.payment;

import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import ua.tqs.joyride.entity.payment.Refund;
import ua.tqs.joyride.entity.payment.RefundStatus;
import ua.tqs.joyride.exception.PaymentGatewayException;
import ua.tqs.joyride.repository.payment.RefundRepository;

/**
 * Sends recorded refunds to the payment provider (SCRUM-61), only once the cancellation that recorded them is
 * committed: a cancellation rolled back never gave money back. A refund is sent with the amount recorded and the
 * idempotency key {@code cancel-<booking id>}, so sending it again (after a failure, or twice at once) never refunds
 * twice, and never with another amount. It becomes {@code SUCCEEDED} once the provider takes it; one the provider did
 * not take stays {@code PENDING} and {@link RefundRetryJob} sends it again.
 */
@Component
public class RefundSender {

    private static final Logger LOG = LoggerFactory.getLogger(RefundSender.class);

    private final RefundRepository refunds;
    private final PaymentGatewayPort gateway;
    private final TransactionTemplate newTransaction;

    public RefundSender(RefundRepository refunds, PaymentGatewayPort gateway, PlatformTransactionManager transactions) {
        this.refunds = refunds;
        this.gateway = gateway;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Sends the refund once the current transaction is committed (at once when there is none). */
    public void sendAfterCommit(Refund refund) {
        UUID refundId = refund.getId();
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            send(refundId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                // The cancellation is committed whatever happens here: a refund not sent is sent again later
                try {
                    send(refundId);
                } catch (RuntimeException e) {
                    LOG.error("Refund {} could not be sent; it will be sent again", refundId, e);
                }
            }
        });
    }

    /** Sends the refunds still {@code PENDING} that were recorded before this instant, oldest first. */
    public void sendPendingRecordedBefore(Instant before) {
        refunds.findPendingRecordedBefore(before).forEach(this::send);
    }

    /**
     * Sends one refund, in its own transaction, with the refund locked; one already taken by the provider is left
     * alone. A provider error leaves it {@code PENDING}, to be sent again.
     */
    public void send(UUID refundId) {
        newTransaction.executeWithoutResult(status -> refunds.findByIdForUpdate(refundId)
                .filter(refund -> refund.getStatus() == RefundStatus.PENDING)
                .ifPresent(this::sendToProvider));
    }

    private void sendToProvider(Refund refund) {
        try {
            gateway.refund(refund.getPayment().getExternalId(), refund.getAmount(),
                    "cancel-" + refund.getBooking().getId());
            refund.setStatus(RefundStatus.SUCCEEDED);
        } catch (PaymentGatewayException e) {
            LOG.warn("The payment provider did not take refund {} of {} EUR; it will be sent again", refund.getId(),
                    refund.getAmount(), e);
        }
    }
}
