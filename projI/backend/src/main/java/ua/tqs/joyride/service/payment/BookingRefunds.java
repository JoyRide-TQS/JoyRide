package ua.tqs.joyride.service.payment;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import ua.tqs.joyride.entity.payment.PaymentChannel;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.payment.PaymentGateway;
import ua.tqs.joyride.repository.payment.PaymentAllocRepository;

/**
 * Refunds of the bookings of a cancelled trip (SCRUM-55): a confirmed booking paid online gets its full price back
 * through the payment gateway (AC7); an unpaid booking, or one paid in person, gets nothing back (AC8).
 */
@Service
public class BookingRefunds {

    /** The methods paid through the payment provider: card and MB WAY. */
    private static final Set<PaymentMethodType> ONLINE = Arrays.stream(PaymentMethodType.values())
            .filter(method -> method.getChannel() == PaymentChannel.ONLINE)
            .collect(Collectors.toCollection(() -> EnumSet.noneOf(PaymentMethodType.class)));

    private final PaymentAllocRepository paymentAllocs;
    private final PaymentGateway gateway;

    public BookingRefunds(PaymentAllocRepository paymentAllocs, PaymentGateway gateway) {
        this.paymentAllocs = paymentAllocs;
        this.gateway = gateway;
    }

    /** Refunds the booking's full price if it was confirmed and paid online; whether it was refunded. */
    public boolean refundIfPaidOnline(Booking booking) {
        if (booking.getStatus().getStatus() != BookingState.CONFIRMED
                || !paymentAllocs.isPaidWith(booking.getId(), ONLINE)) {
            return false;
        }
        gateway.refund(booking, booking.getPrice());
        return true;
    }
}
