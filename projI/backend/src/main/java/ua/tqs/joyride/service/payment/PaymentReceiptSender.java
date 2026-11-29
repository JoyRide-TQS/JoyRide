package ua.tqs.joyride.service.payment;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.identity.AccountDirectory;
import ua.tqs.joyride.identity.DirectoryAccount;

/**
 * Emails the tourist the receipt of a successful payment (SCRUM-279), only once the payment is committed and in the
 * background, so neither Stripe's webhook nor the payment waits for, or fails because of, the email. The address and
 * name come from the identity provider when the email is sent and are never stored. One attempt: a receipt that could
 * not be sent, or still waiting when the backend stops, may be lost; the log names the payment, never the person.
 * Created by {@code EmailConfig}.
 */
public class PaymentReceiptSender implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(PaymentReceiptSender.class);

    private final AccountDirectory accounts;
    private final ReceiptEmailPort email;
    private final Executor background;

    public PaymentReceiptSender(AccountDirectory accounts, ReceiptEmailPort email, Executor background) {
        this.accounts = accounts;
        this.email = email;
        this.background = background;
    }

    /**
     * Sends the receipt of this confirmed payment once the current transaction is committed (at once when there is
     * none). Nothing is sent if it is rolled back. Never throws.
     */
    public void sendAfterCommit(Payment payment) {
        PaymentReceipt receipt;
        String accountId;
        try {
            receipt = PaymentReceipt.of(payment);
            accountId = payment.getTourist().getUser().getExternalId();
        } catch (RuntimeException e) {
            // The money was taken: the payment is confirmed even if its receipt cannot be written
            LOG.error("The receipt of payment {} could not be prepared; not sent", payment.getId(), e);
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            enqueue(accountId, receipt);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                enqueue(accountId, receipt);
            }
        });
    }

    private void enqueue(String accountId, PaymentReceipt receipt) {
        try {
            background.execute(() -> send(accountId, receipt));
        } catch (RuntimeException e) {
            LOG.warn("The receipt of payment {} could not be queued ({}); not sent", receipt.paymentId(),
                    e.getClass().getSimpleName());
        }
    }

    private void send(String accountId, PaymentReceipt receipt) {
        try {
            DirectoryAccount account = accounts.findAccount(accountId).orElse(null);
            if (account == null || account.email() == null || account.email().isBlank()) {
                LOG.warn("No email address for the receipt of payment {}; not sent", receipt.paymentId());
                return;
            }
            String name = Stream.of(account.firstName(), account.lastName())
                    .filter(Objects::nonNull)
                    .collect(Collectors.joining(" "));
            email.send(account.email(), name, receipt);
        } catch (RuntimeException e) {
            // Only the kind of failure: another error's message could hold the address
            LOG.warn("The receipt of payment {} was not sent ({})", receipt.paymentId(), e.getClass().getSimpleName());
        }
    }

    /** Stops the background thread when the application stops. */
    @Override
    public void close() {
        if (background instanceof ExecutorService service) {
            service.shutdown();
        }
    }
}
