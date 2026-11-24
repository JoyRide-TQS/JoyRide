package ua.tqs.joyride.service.payment;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentChannel;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;
import ua.tqs.joyride.entity.payment.Refund;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.repository.payment.PaymentRepository;
import ua.tqs.joyride.repository.payment.RefundRepository;
import ua.tqs.joyride.service.tourist.RefundPolicy;

/**
 * The one way a cancelled booking's money goes back (SCRUM-55, SCRUM-61), whoever cancels it: the tourist (by the
 * time left before the trip, BR16) or the operator who cancels the trip (in full, SCRUM-55 AC7). Only a booking paid
 * online is refunded; one paid in person, or not paid, gets nothing back (SCRUM-55 AC8).
 * <p>
 * The payment is locked while its refunds are added up, so they never come to more than it (BR27). The refund is
 * recorded with the cancellation and sent to the payment provider once that is committed ({@link RefundSender}): if
 * the cancellation is rolled back, nothing was sent; if the provider does not take it, it is sent again later, with
 * the same amount and idempotency key.
 */
@Service
public class BookingRefunds {

    /** The methods paid through the payment provider: card and MB WAY. */
    private static final Set<PaymentMethodType> ONLINE = Arrays.stream(PaymentMethodType.values())
            .filter(method -> method.getChannel() == PaymentChannel.ONLINE)
            .collect(Collectors.toCollection(() -> EnumSet.noneOf(PaymentMethodType.class)));

    private static final BigDecimal NOTHING = BigDecimal.ZERO.setScale(2);

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final RefundSender sender;
    private final Clock clock;

    public BookingRefunds(PaymentRepository payments, RefundRepository refunds, RefundSender sender, Clock clock) {
        this.payments = payments;
        this.refunds = refunds;
        this.sender = sender;
        this.clock = clock;
    }

    /** SCRUM-55 AC7: the full price of a confirmed booking paid online; whether anything is refunded. */
    public boolean refundIfPaidOnline(Booking booking) {
        return booking.getStatus().getStatus() == BookingState.CONFIRMED && refund(booking, 100).signum() > 0;
    }

    /**
     * Gives back {@code percent} of the booking's price, rounded down to the cent, to the online payment that paid it,
     * within what is left of that payment (BR27; refused otherwise). Returns what is given back: nothing when the
     * booking was not paid online or the percentage gives nothing. A payment given back whole is {@code REFUNDED}.
     */
    public BigDecimal refund(Booking booking, int percent) {
        Optional<Payment> paidWith = payments.lockPaymentOfBooking(booking.getId(), ONLINE);
        BigDecimal amount = RefundPolicy.amount(booking.getPrice(), percent);
        if (paidWith.isEmpty() || amount.signum() == 0) {
            return NOTHING;
        }
        Payment payment = paidWith.get();
        BigDecimal alreadyRefunded = refunds.refundedOfPayment(payment.getId());
        RefundPolicy.ensureWithinPaid(payment.getAmount(), alreadyRefunded, amount);

        Refund refund = new Refund();
        refund.setPayment(payment);
        refund.setBooking(booking);
        refund.setAmount(amount);
        refund.setPercent(percent);
        refund.setCreatedAt(clock.instant());
        sender.sendAfterCommit(refunds.save(refund));
        if (alreadyRefunded.add(amount).compareTo(payment.getAmount()) == 0) {
            payment.setStatus(PaymentStatus.REFUNDED);
        }
        return amount;
    }
}
