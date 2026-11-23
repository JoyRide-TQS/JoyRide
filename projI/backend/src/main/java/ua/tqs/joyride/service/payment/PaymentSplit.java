package ua.tqs.joyride.service.payment;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentAlloc;
import ua.tqs.joyride.entity.tourist.Booking;

/**
 * BR25: how a payment is split between the companies whose trips it pays. Each booking's price goes to the company
 * of its trip, so the parts always add up exactly, to the cent, to the amount paid.
 */
public final class PaymentSplit {

    /** Purpose of the allocations of a booking's price (other purposes, e.g. overtime, come in later stories). */
    public static final String BOOKING_PURPOSE = "BOOKING";

    private PaymentSplit() {
    }

    /**
     * One allocation per booking, to the company of its trip, for the booking's price.
     *
     * @throws IllegalArgumentException when there are no bookings
     * @throws IllegalStateException when the prices of the bookings do not add up to the amount of the payment
     */
    public static List<PaymentAlloc> allocate(Payment payment, List<Booking> bookings) {
        if (bookings.isEmpty()) {
            throw new IllegalArgumentException("A payment pays at least one booking.");
        }
        List<PaymentAlloc> allocations = bookings.stream().map(booking -> allocation(payment, booking)).toList();
        BigDecimal allocated = allocations.stream().map(PaymentAlloc::getAmount).reduce(BigDecimal.ZERO,
                BigDecimal::add);
        if (allocated.compareTo(payment.getAmount()) != 0) {
            throw new IllegalStateException("The bookings add up to %s, but the payment is of %s.".formatted(
                    allocated, payment.getAmount()));
        }
        return allocations;
    }

    /** The part of each company (by id), in the order the companies first appear. */
    public static Map<UUID, BigDecimal> byCompany(List<PaymentAlloc> allocations) {
        Map<UUID, BigDecimal> parts = new LinkedHashMap<>();
        for (PaymentAlloc allocation : allocations) {
            parts.merge(allocation.getCompany().getId(), allocation.getAmount(), BigDecimal::add);
        }
        return parts;
    }

    private static PaymentAlloc allocation(Payment payment, Booking booking) {
        PaymentAlloc allocation = new PaymentAlloc();
        allocation.setPayment(payment);
        allocation.setBooking(booking);
        allocation.setCompany(booking.getTrip().getCompany());
        allocation.setAmount(booking.getPrice());
        allocation.setPurpose(BOOKING_PURPOSE);
        return allocation;
    }
}
