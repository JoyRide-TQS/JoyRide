package ua.tqs.joyride.service.operator;

import java.util.List;

import org.springframework.stereotype.Service;

import ua.tqs.joyride.dto.operator.CompanyProblemReportResponse;
import ua.tqs.joyride.repository.tourist.ProblemReportRepository;
import ua.tqs.joyride.security.CurrentUserProvider;

/** Skeleton for the tests (SCRUM-65, step 1); implemented in step 2. */
@Service
public class CompanyProblemReportService {

    @SuppressWarnings("java:S1186") // skeleton
    public CompanyProblemReportService(ProblemReportRepository reports, CurrentUserProvider currentUser) {
    }

    public List<CompanyProblemReportResponse> list() {
        throw new UnsupportedOperationException("SCRUM-65, step 2");
    }
}
