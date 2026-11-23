package ua.tqs.joyride.service.payment;

import java.time.Clock;
import java.time.Duration;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends again the refunds the payment provider did not take (SCRUM-61), e.g. while it was unreachable, every
 * {@code joyride.refunds.retry-interval}. Only refunds recorded at least {@link #GRACE} ago, so one whose cancellation
 * just committed is left to be sent by it.
 */
@Component
public class RefundRetryJob {

    static final Duration GRACE = Duration.ofMinutes(1);

    private final RefundSender sender;
    private final Clock clock;

    public RefundRetryJob(RefundSender sender, Clock clock) {
        this.sender = sender;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${joyride.refunds.retry-interval}")
    public void sendPendingRefunds() {
        sender.sendPendingRecordedBefore(clock.instant().minus(GRACE));
    }
}
