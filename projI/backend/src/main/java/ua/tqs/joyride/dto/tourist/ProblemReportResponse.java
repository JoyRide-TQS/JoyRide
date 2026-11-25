package ua.tqs.joyride.dto.tourist;

import java.time.Instant;
import java.util.UUID;

/** A problem the tourist reported (SCRUM-65), with the booking and the vehicle it is about. */
public record ProblemReportResponse(
        UUID id,
        UUID bookingId,
        UUID vehicleId,
        String description,
        Instant createdAt) {
}
