package ua.tqs.joyride.service.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.tourist.Booking;

/**
 * What the tourist is told after a successful payment (SCRUM-279): the receipt (payment, date, method, total) and its
 * reservations, in chronological order of their trips. A copy of the data, so it can be sent after the transaction
 * that confirmed the payment is over. It is not a fiscal invoice.
 */
public record PaymentReceipt(UUID paymentId, Instant paidAt, PaymentMethodType method, BigDecimal total,
        List<Reservation> reservations) {

    /** One booked trip. */
    public record Reservation(String code, String tripTitle, String companyName, Instant scheduledStart, Integer seats,
            BigDecimal price) {
    }

    public PaymentReceipt {
        reservations = List.copyOf(reservations);
    }

    /** The receipt of a confirmed payment; call it while its bookings can still be loaded. */
    static PaymentReceipt of(Payment payment) {
        return new PaymentReceipt(payment.getId(), payment.getConfirmedAt(), payment.getMethod().getMethod(),
                payment.getAmount(), payment.getBookings().stream()
                        .sorted(Comparator.comparing((Booking booking) -> booking.getTrip().getScheduledStart()))
                        .map(booking -> new Reservation(booking.getCode(), booking.getTrip().getTitle(),
                                booking.getTrip().getCompany().getName(), booking.getTrip().getScheduledStart(),
                                booking.getSeats(), booking.getPrice()))
                        .toList());
    }
}
