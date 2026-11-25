package ua.tqs.joyride.service.tourist;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Service;

import ua.tqs.joyride.dto.tourist.ProblemReportRequest;
import ua.tqs.joyride.dto.tourist.ProblemReportResponse;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.ProblemReportRepository;
import ua.tqs.joyride.security.CurrentUserProvider;

/** Skeleton for the tests (SCRUM-65, step 1); implemented in step 2. */
@Service
public class ProblemReportService {

    @SuppressWarnings("java:S1186") // skeleton
    public ProblemReportService(ProblemReportRepository reports, BookingRepository bookings,
            CurrentUserProvider currentUser, Clock clock) {
    }

    public ProblemReportResponse report(UUID bookingId, ProblemReportRequest request) {
        throw new UnsupportedOperationException("SCRUM-65, step 2");
    }
}
