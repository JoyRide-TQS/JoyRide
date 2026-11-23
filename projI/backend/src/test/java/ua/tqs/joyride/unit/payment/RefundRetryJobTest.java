package ua.tqs.joyride.unit.payment;

import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.service.payment.RefundRetryJob;
import ua.tqs.joyride.service.payment.RefundSender;

/**
 * The job that sends again the refunds the payment provider did not take (SCRUM-61): the ones recorded more than a
 * minute ago, so one whose cancellation just committed is left to be sent by it.
 */
@ExtendWith(MockitoExtension.class)
class RefundRetryJobTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");

    @Mock
    private RefundSender sender;

    @Test
    void sendsAgainThePendingRefundsRecordedMoreThanAMinuteAgo() {
        RefundRetryJob job = new RefundRetryJob(sender, Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE));

        job.sendPendingRefunds();

        verify(sender).sendPendingRecordedBefore(Instant.parse("2026-12-01T08:59:00Z"));
    }
}
