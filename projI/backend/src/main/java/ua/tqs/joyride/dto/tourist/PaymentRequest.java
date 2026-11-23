package ua.tqs.joyride.dto.tourist;

import jakarta.validation.constraints.NotNull;

import ua.tqs.joyride.entity.payment.PaymentMethodType;

/** Paying a booking or an itinerary online (SCRUM-62), with an online method ({@code CARD} or {@code MB_WAY}). */
public record PaymentRequest(@NotNull PaymentMethodType method) {
}
