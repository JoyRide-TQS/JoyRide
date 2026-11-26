package ua.tqs.joyride.service.operator;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Money a company received or gave back (SCRUM-72): its part of a confirmed payment (a positive amount) or a refund (a
 * negative amount), when it happened, and the trip and vehicle (null when the trip has none) it counts for.
 */
public record MoneyMovement(Instant at, BigDecimal amount, UUID tripId, UUID vehicleId) {
}
