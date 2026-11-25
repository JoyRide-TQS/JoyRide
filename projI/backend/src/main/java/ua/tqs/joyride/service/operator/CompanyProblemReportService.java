package ua.tqs.joyride.service.operator;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.CompanyProblemReportResponse;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.repository.tourist.ProblemReportRepository;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * The problems tourists reported with the vehicles of the operator's company (SCRUM-65), newest first. They are read by
 * company (BR3), so every operator of it sees them, whenever they joined.
 */
@Service
@Transactional(readOnly = true)
public class CompanyProblemReportService {

    private final ProblemReportRepository reports;
    private final CurrentUserProvider currentUser;

    public CompanyProblemReportService(ProblemReportRepository reports, CurrentUserProvider currentUser) {
        this.reports = reports;
        this.currentUser = currentUser;
    }

    public List<CompanyProblemReportResponse> list() {
        UUID companyId = currentUser.currentUser().companyId();
        if (companyId == null) {
            throw new ForbiddenException("Only operators of a company can see its problem reports.");
        }
        return reports.findAllOfCompany(companyId).stream()
                .map(CompanyProblemReportResponse::from)
                .toList();
    }
}
