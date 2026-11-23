package ua.tqs.joyride.unit.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.Refund;
import ua.tqs.joyride.entity.payment.RefundStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.exception.PaymentGatewayException;
import ua.tqs.joyride.repository.payment.RefundRepository;
import ua.tqs.joyride.service.payment.PaymentGatewayPort;
import ua.tqs.joyride.service.payment.RefundSender;

/**
 * Sending recorded refunds to the payment provider (SCRUM-61), with the gateway mocked: only once the cancellation is
 * committed; with the amount recorded and the booking as idempotency key, so sending again never refunds twice nor
 * another amount; SUCCEEDED once taken, and left PENDING (to be sent again) when the provider fails.
 */
@ExtendWith(MockitoExtension.class)
class RefundSenderTest {

    private static final String INTENT_ID = "pi_test_1";

    @Mock
    private RefundRepository refunds;

    @Mock
    private PaymentGatewayPort gateway;

    /** No real transactions: each one runs its callback at once. */
    @Mock
    private PlatformTransactionManager transactions;

    private RefundSender sender;

    @BeforeEach
    void setUp() {
        sender = new RefundSender(refunds, gateway, transactions);
    }

    @AfterEach
    void endTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Nested
    class Send {

        @Test
        void sendsTheRecordedAmountWithTheBookingAsIdempotencyKey() {
            Refund refund = recorded("7.50");

            sender.send(refund.getId());

            verify(gateway).refund(INTENT_ID, new BigDecimal("7.50"), "cancel-" + refund.getBooking().getId());
            assertThat(refund.getStatus()).isEqualTo(RefundStatus.SUCCEEDED);
        }

        /** Sent twice (the job and the commit at once, or two retries): the second finds it taken. */
        @Test
        void aRefundAlreadyTakenIsNotSentAgain() {
            Refund refund = recorded("7.50");
            refund.setStatus(RefundStatus.SUCCEEDED);

            sender.send(refund.getId());

            verifyNoInteractions(gateway);
        }

        /** Stripe unreachable: the refund stays PENDING, to be sent again; the caller is not interrupted. */
        @Test
        void aProviderErrorLeavesItPendingToBeSentAgain() {
            Refund refund = recorded("7.50");
            doThrow(new PaymentGatewayException("Stripe is down", null)).when(gateway).refund(any(), any(), any());

            assertThatCode(() -> sender.send(refund.getId())).doesNotThrowAnyException();
            assertThat(refund.getStatus()).isEqualTo(RefundStatus.PENDING);
        }

        @Test
        void anUnknownRefundIsIgnored() {
            UUID unknown = UUID.randomUUID();
            when(refunds.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

            sender.send(unknown);

            verifyNoInteractions(gateway);
        }
    }

    @Nested
    class AfterTheCommit {

        /** Within a transaction (the cancellation): nothing is sent before it commits, then the refund is. */
        @Test
        void isSentOnlyOnceTheTransactionCommits() {
            Refund refund = recorded("20.00");
            TransactionSynchronizationManager.initSynchronization();

            sender.sendAfterCommit(refund);

            verifyNoInteractions(gateway);
            commit();
            verify(gateway).refund(INTENT_ID, new BigDecimal("20.00"), "cancel-" + refund.getBooking().getId());
        }

        /** A rolled-back cancellation never commits, so nothing is ever sent. */
        @Test
        void isNeverSentWhenTheTransactionRollsBack() {
            Refund refund = recorded("20.00");
            TransactionSynchronizationManager.initSynchronization();

            sender.sendAfterCommit(refund);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

            verifyNoInteractions(gateway);
        }

        /** The cancellation is already committed: an unexpected error while sending is logged, not thrown. */
        @Test
        void anErrorWhileSendingDoesNotReachTheCaller() {
            Refund refund = recorded("20.00");
            TransactionSynchronizationManager.initSynchronization();
            sender.sendAfterCommit(refund);
            when(refunds.findByIdForUpdate(refund.getId())).thenThrow(new IllegalStateException("database down"));

            assertThatCode(this::commit).doesNotThrowAnyException();
        }

        @Test
        void withoutATransactionItIsSentAtOnce() {
            Refund refund = recorded("20.00");

            sender.sendAfterCommit(refund);

            verify(gateway).refund(any(), any(), any());
        }

        private void commit() {
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        }
    }

    /** The job's retry: each refund still PENDING, recorded before the instant, is sent again. */
    @Test
    void sendsAgainThePendingRefundsRecordedBefore() {
        Refund first = recorded("5.00");
        Refund second = recorded("10.00");
        Instant before = Instant.parse("2026-12-01T09:00:00Z");
        when(refunds.findPendingRecordedBefore(before)).thenReturn(List.of(first.getId(), second.getId()));

        sender.sendPendingRecordedBefore(before);

        verify(gateway).refund(INTENT_ID, new BigDecimal("5.00"), "cancel-" + first.getBooking().getId());
        verify(gateway).refund(INTENT_ID, new BigDecimal("10.00"), "cancel-" + second.getBooking().getId());
        verify(gateway, never()).charge(any(), any(), any());
    }

    // ----- Helpers -----

    /** A refund recorded with a cancellation, PENDING, of a payment that Stripe knows as {@link #INTENT_ID}. */
    private Refund recorded(String amount) {
        Payment payment = new Payment();
        payment.setExternalId(INTENT_ID);
        Booking booking = new Booking();
        ReflectionTestUtils.setField(booking, "id", UUID.randomUUID());
        Refund refund = new Refund();
        ReflectionTestUtils.setField(refund, "id", UUID.randomUUID());
        refund.setPayment(payment);
        refund.setBooking(booking);
        refund.setAmount(new BigDecimal(amount));
        refund.setPercent(100);
        lenient().when(refunds.findByIdForUpdate(refund.getId())).thenReturn(Optional.of(refund));
        return refund;
    }
}
