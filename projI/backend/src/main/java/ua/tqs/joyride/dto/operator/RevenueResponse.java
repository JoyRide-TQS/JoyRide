package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.operator.VehicleCategory;

/**
 * A company's revenue in a period (SCRUM-72): its part of the payments confirmed in it minus the refunds made in it,
 * each on its own day in Lisbon time (BR32), in total, by day, by trip and by vehicle.
 */
public record RevenueResponse(
        @Schema(description = "First day of the period (Lisbon time), included", example = "2026-11-02")
        LocalDate from,
        @Schema(description = "Last day of the period (Lisbon time), included", example = "2026-12-01")
        LocalDate to,
        @Schema(description = "Revenue of the whole period; 0.00 when there is none", example = "65.00")
        BigDecimal total,
        @Schema(description = "The days with money received or refunded, oldest first; days without any are left out")
        List<RevenueDay> days,
        @Schema(description = "The trips with revenue in the period, from the highest revenue to the lowest")
        List<RevenueTrip> trips,
        @Schema(description = "The vehicles of those trips, from the highest revenue to the lowest; trips without a "
                + "vehicle (taken out of service) are added up in one entry without vehicleId")
        List<RevenueVehicle> vehicles) {

    public record RevenueDay(
            LocalDate day,
            @Schema(description = "The company's part of the payments confirmed that day")
            BigDecimal received,
            @Schema(description = "The refunds made that day, as a positive amount")
            BigDecimal refunded,
            @Schema(description = "received minus refunded; negative when more was refunded than received")
            BigDecimal revenue) {
    }

    public record RevenueTrip(
            UUID tripId,
            String title,
            @Schema(description = "First stop of the route", example = "Canal Central")
            String departure,
            @Schema(description = "Last stop of the route", example = "Costa Nova")
            String arrival,
            Instant scheduledStart,
            @Schema(description = "The trip's vehicle now; null when it has none")
            String vehicleCode,
            BigDecimal revenue) {
    }

    public record RevenueVehicle(
            @Schema(description = "Null for the trips without a vehicle")
            UUID vehicleId,
            String code,
            VehicleCategory type,
            BigDecimal revenue) {
    }
}
