package ua.tqs.joyride.dto.operator;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.ProblemReport;

/** A problem reported with a vehicle of the operator's company (SCRUM-65); nothing says who the tourist is. */
public record CompanyProblemReportResponse(
        UUID id,
        UUID vehicleId,
        String vehicleCode,
        String bookingCode,
        UUID tripId,
        String tripTitle,
        String description,
        Instant createdAt,
        @Schema(description = "Whether the logged-in operator has read it")
        boolean read) {

    public static CompanyProblemReportResponse from(ProblemReport report, boolean read) {
        Vehicle vehicle = report.getVehicle();
        Booking booking = report.getBooking();
        Trip trip = booking.getTrip();
        return new CompanyProblemReportResponse(report.getId(), vehicle.getId(), vehicle.getCode(), booking.getCode(),
                trip.getId(), trip.getTitle(), report.getDescription(), report.getCreatedAt(), read);
    }
}
