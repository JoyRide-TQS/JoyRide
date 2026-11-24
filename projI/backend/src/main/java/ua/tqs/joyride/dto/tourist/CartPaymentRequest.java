package ua.tqs.joyride.dto.tourist;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import ua.tqs.joyride.entity.payment.PaymentMethodType;

/**
 * Paying the tourist's cart in one payment (SCRUM-62): bookings of single trips and whole itineraries, with an online
 * method ({@code CARD} or {@code MB_WAY}).
 */
public record CartPaymentRequest(@NotNull PaymentMethodType method, @NotEmpty List<@NotNull UUID> bookingIds) {
}
