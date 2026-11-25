package ua.tqs.joyride.dto.operator;

import java.time.Instant;
import java.util.UUID;

/** A problem reported with a vehicle of the operator's company (SCRUM-65); nothing says who the tourist is. */
public record CompanyProblemReportResponse(
        UUID id,
        UUID vehicleId,
        String vehicleCode,
        String bookingCode,
        UUID tripId,
        String tripTitle,
        String description,
        Instant createdAt) {
}
