package ua.tqs.joyride.support;

import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import ua.tqs.joyride.adapter.email.FakeReceiptEmailAdapter;
import ua.tqs.joyride.service.payment.PaymentReceipt;

/**
 * Test stand-in for receipt emails (SCRUM-279): extends {@link FakeReceiptEmailAdapter} (so no request leaves the
 * backend) while recording delivery attempts and allowing a scripted failure without {@code @MockitoBean}, keeping a
 * single shared {@link ApiIntegrationTest} context.
 */
public class RecordingReceiptEmail extends FakeReceiptEmailAdapter {

    /** One call to {@link #send(String, String, PaymentReceipt)}, whether delivered or failed. */
    public record Attempt(String email, String name, PaymentReceipt receipt, boolean delivered) {
    }

    private final BlockingQueue<Attempt> attempts = new LinkedBlockingQueue<>();
    private final AtomicReference<RuntimeException> nextFailure = new AtomicReference<>();

    @Override
    public void send(String email, String name, PaymentReceipt receipt) {
        RuntimeException failure = nextFailure.getAndSet(null);
        if (failure != null) {
            attempts.add(new Attempt(email, name, receipt, false));
            throw failure;
        }
        super.send(email, name, receipt);
        attempts.add(new Attempt(email, name, receipt, true));
    }

    public void failNext(RuntimeException failure) {
        nextFailure.set(failure);
    }

    public Attempt awaitAttempt(Duration timeout) throws InterruptedException {
        return attempts.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    public void clear() {
        attempts.clear();
        nextFailure.set(null);
    }
}
