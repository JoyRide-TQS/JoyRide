package ua.tqs.joyride.repository.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import ua.tqs.joyride.entity.operator.VehicleCategory;

/**
 * Money a company received (its part of a confirmed payment) or refunded, when, and the trip and vehicle it counts for,
 * with what the revenue dashboard shows of them (SCRUM-72). The vehicle fields are null for a trip without a vehicle.
 */
public record RevenueRow(Instant at, BigDecimal amount, UUID tripId, String tripTitle, String route,
        Instant scheduledStart, UUID vehicleId, String vehicleCode, VehicleCategory vehicleType) {
}
