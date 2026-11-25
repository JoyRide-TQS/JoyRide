package ua.tqs.joyride.service.tourist;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.tourist.ProblemReportRequest;
import ua.tqs.joyride.dto.tourist.ProblemReportResponse;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.entity.tourist.ProblemReport;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.ProblemReportRepository;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * Reporting a problem with a vehicle (SCRUM-65, BR28): only the tourist of a COMPLETED booking, as many times as they
 * want and with no time limit. The report keeps the vehicle of the booking's trip. It opens no maintenance ticket and
 * leaves the vehicle as it is: the operators of the vehicle's company read it and decide.
 */
@Service
@Transactional
public class ProblemReportService {

    private final ProblemReportRepository reports;
    private final BookingRepository bookings;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    public ProblemReportService(ProblemReportRepository reports, BookingRepository bookings,
            CurrentUserProvider currentUser, Clock clock) {
        this.reports = reports;
        this.bookings = bookings;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    public ProblemReportResponse report(UUID bookingId, ProblemReportRequest request) {
        Booking booking = findOwnBooking(bookingId);
        BookingState state = booking.getStatus().getStatus();
        if (state != BookingState.COMPLETED) {
            throw new BusinessRuleException("This booking is " + state
                    + ": a problem can only be reported once the trip is completed.");
        }
        Vehicle vehicle = booking.getTrip().getVehicle();
        if (vehicle == null) {
            throw new BusinessRuleException("This booking's trip has no vehicle to report.");
        }

        ProblemReport report = new ProblemReport();
        report.setBooking(booking);
        report.setVehicle(vehicle);
        report.setDescription(request.description().trim());
        report.setCreatedAt(clock.instant());
        return ProblemReportResponse.from(reports.save(report));
    }

    /** AC2: whose it is is checked before anything else, so another tourist's booking tells nothing about itself. */
    private Booking findOwnBooking(UUID bookingId) {
        Booking booking = bookings.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking " + bookingId + " not found."));
        Tourist tourist = booking.getTourist();
        if (tourist == null || !tourist.getUserId().equals(currentUser.currentUser().userId())) {
            throw new ForbiddenException("The booking belongs to another tourist.");
        }
        return booking;
    }
}
