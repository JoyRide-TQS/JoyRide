package ua.tqs.joyride.unit.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.payment.Refund;
import ua.tqs.joyride.entity.payment.RefundStatus;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.payment.RefundRepository;
import ua.tqs.joyride.service.payment.BookingRefunds;
import ua.tqs.joyride.service.payment.RefundSender;

/**
 * The one way a cancelled booking's money goes back (SCRUM-55, SCRUM-61). A trip cancelled by its operator: a
 * confirmed booking paid online (card, MB WAY) is refunded in full (AC7); one paid in person, or not paid, gets
 * nothing back (AC8). Any refund is recorded PENDING and handed to the {@link RefundSender} for after the commit, never
 * more than is left of the payment (BR27).
 */
@ExtendWith(MockitoExtension.class)
class BookingRefundsTest {

    private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
    private static final Set<PaymentMethodType> ONLINE = Set.of(PaymentMethodType.CARD, PaymentMethodType.MB_WAY);

    @Mock
    private PaymentRepository payments;

    @Mock
    private RefundRepository refunds;

    @Mock
    private RefundSender sender;

    private BookingRefunds bookingRefunds;

    @BeforeEach
    void setUp() {
        lenient().when(refunds.refundedOfPayment(any())).thenReturn(BigDecimal.ZERO);
        lenient().when(refunds.save(any(Refund.class))).thenAnswer(call -> call.getArgument(0));
        bookingRefunds = new BookingRefunds(payments, refunds, sender, Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE));
    }

    @Test
    void refundsTheFullPriceOfAConfirmedBookingPaidOnline() {
        Booking booking = booking(BookingState.CONFIRMED, "45.00");
        Payment payment = paidOnline(booking, "45.00");

        boolean refunded = bookingRefunds.refundIfPaidOnline(booking);

        assertThat(refunded).isTrue();
        Refund sent = sentRefund();
        assertThat(sent.getBooking()).isEqualTo(booking);
        assertThat(sent.getPayment()).isEqualTo(payment);
        assertThat(sent.getAmount()).isEqualByComparingTo("45.00");
        assertThat(sent.getPercent()).isEqualTo(100);
        assertThat(sent.getStatus()).isEqualTo(RefundStatus.PENDING);
        assertThat(sent.getCreatedAt()).isEqualTo(NOW);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void doesNotRefundABookingPaidInPerson() {
        Booking booking = booking(BookingState.CONFIRMED, "45.00");
        when(payments.lockPaymentOfBooking(booking.getId(), ONLINE)).thenReturn(Optional.empty());

        boolean refunded = bookingRefunds.refundIfPaidOnline(booking);

        assertThat(refunded).isFalse();
        verify(refunds, never()).save(any());
        verifyNoInteractions(sender);
    }

    @Test
    void doesNotRefundAnUnpaidBooking() {
        Booking booking = booking(BookingState.PENDING_PAYMENT, "45.00");

        boolean refunded = bookingRefunds.refundIfPaidOnline(booking);

        assertThat(refunded).isFalse();
        verifyNoInteractions(payments, sender);
    }

    /** A part of the price, rounded down to the cent (BR16); part of the payment, which stays SUCCEEDED. */
    @Test
    void refundsAPercentageRoundedDownToTheCent() {
        Booking booking = booking(BookingState.CONFIRMED, "3.33");
        Payment payment = paidOnline(booking, "3.33");

        BigDecimal refunded = bookingRefunds.refund(booking, 50);

        assertThat(refunded).isEqualByComparingTo("1.66");
        assertThat(sentRefund().getPercent()).isEqualTo(50);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
    }

    /** 0% (less than 2h before the trip): nothing to give back, nothing recorded. */
    @Test
    void nothingIsRecordedForARefundOfNothing() {
        Booking booking = booking(BookingState.CONFIRMED, "20.00");
        paidOnline(booking, "20.00");

        assertThat(bookingRefunds.refund(booking, 0)).isEqualByComparingTo("0");
        verify(refunds, never()).save(any());
        verifyNoInteractions(sender);
    }

    /** BR27: what other bookings of the payment got back counts; together never more than the payment. */
    @Test
    void neverRefundsMoreThanIsLeftOfThePayment() {
        Booking booking = booking(BookingState.CONFIRMED, "20.00");
        Payment payment = paidOnline(booking, "30.00");
        when(refunds.refundedOfPayment(payment.getId())).thenReturn(new BigDecimal("10.01"));

        assertThatThrownBy(() -> bookingRefunds.refund(booking, 100)).isInstanceOf(BusinessRuleException.class);
        verify(refunds, never()).save(any());
        verifyNoInteractions(sender);
    }

    // ----- Helpers -----

    private static Booking booking(BookingState state, String price) {
        BookingStatus status = new BookingStatus();
        status.setStatus(state);
        Booking booking = new Booking();
        ReflectionTestUtils.setField(booking, "id", UUID.randomUUID());
        booking.setStatus(status);
        booking.setPrice(new BigDecimal(price));
        return booking;
    }

    /** The successful online payment, of this amount, that paid the booking. */
    private Payment paidOnline(Booking booking, String amount) {
        Payment payment = new Payment();
        ReflectionTestUtils.setField(payment, "id", UUID.randomUUID());
        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setAmount(new BigDecimal(amount));
        when(payments.lockPaymentOfBooking(eq(booking.getId()), eq(ONLINE))).thenReturn(Optional.of(payment));
        return payment;
    }

    /** The refund recorded and handed to the sender, for after the commit. */
    private Refund sentRefund() {
        ArgumentCaptor<Refund> sent = ArgumentCaptor.forClass(Refund.class);
        verify(sender).sendAfterCommit(sent.capture());
        verify(refunds).save(sent.getValue());
        return sent.getValue();
    }
}
