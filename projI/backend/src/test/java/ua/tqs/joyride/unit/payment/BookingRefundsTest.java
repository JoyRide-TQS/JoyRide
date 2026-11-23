package ua.tqs.joyride.unit.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.BookingStatus;
import ua.tqs.joyride.payment.PaymentGateway;
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;
import ua.tqs.joyride.service.payment.BookingRefunds;

/**
 * Refunds of cancelled trips (SCRUM-55 AC7, AC8): a confirmed booking paid online (card, MB WAY) is refunded in full
 * through the payment gateway; an unpaid booking, or one paid in person (cash, card at the counter), is not.
 */
@ExtendWith(MockitoExtension.class)
class BookingRefundsTest {

    private static final Set<PaymentMethodType> ONLINE = Set.of(PaymentMethodType.CARD, PaymentMethodType.MB_WAY);

    @Mock
    private PaymentAllocRepository paymentAllocs;

    @Mock
    private PaymentGateway gateway;

    private BookingRefunds refunds;

    @BeforeEach
    void setUp() {
        refunds = new BookingRefunds(paymentAllocs, gateway);
    }

    @Test
    void refundsTheFullPriceOfAConfirmedBookingPaidOnline() {
        Booking booking = booking(BookingState.CONFIRMED, "45.00");
        when(paymentAllocs.isPaidWith(booking.getId(), ONLINE)).thenReturn(true);

        boolean refunded = refunds.refundIfPaidOnline(booking);

        assertThat(refunded).isTrue();
        verify(gateway).refund(booking, new BigDecimal("45.00"));
    }

    @Test
    void doesNotRefundABookingPaidInPerson() {
        Booking booking = booking(BookingState.CONFIRMED, "45.00");
        when(paymentAllocs.isPaidWith(booking.getId(), ONLINE)).thenReturn(false);

        boolean refunded = refunds.refundIfPaidOnline(booking);

        assertThat(refunded).isFalse();
        verify(gateway, never()).refund(any(), any());
    }

    @Test
    void doesNotRefundAnUnpaidBooking() {
        Booking booking = booking(BookingState.PENDING_PAYMENT, "45.00");
        lenient().when(paymentAllocs.isPaidWith(any(), any())).thenReturn(false);

        boolean refunded = refunds.refundIfPaidOnline(booking);

        assertThat(refunded).isFalse();
        verify(gateway, never()).refund(any(), any());
    }

    private static Booking booking(BookingState state, String price) {
        BookingStatus status = new BookingStatus();
        status.setStatus(state);
        Booking booking = new Booking();
        ReflectionTestUtils.setField(booking, "id", UUID.randomUUID());
        booking.setStatus(status);
        booking.setPrice(new BigDecimal(price));
        return booking;
    }
}
