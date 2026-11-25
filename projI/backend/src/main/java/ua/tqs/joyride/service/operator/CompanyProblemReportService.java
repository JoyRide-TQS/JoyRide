package ua.tqs.joyride.service.operator;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.CompanyProblemReportResponse;
import ua.tqs.joyride.entity.tourist.ProblemReport;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.tourist.ProblemReportRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * The problems tourists reported with the vehicles of the operator's company (SCRUM-65), newest first. They are read by
 * company (BR3), so every operator of it sees them, whenever they joined. Each
 * operator has their own reports left to read.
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
        CurrentUser operator = operator();
        Set<UUID> read = reports.findIdsReadBy(operator.userId());
        return reports.findAllOfCompany(operator.companyId()).stream()
                .map(report -> CompanyProblemReportResponse.from(report, read.contains(report.getId())))
                .toList();
    }

    /** The logged-in operator read the report; their colleagues still have it to read. */
    @Transactional
    public void markRead(UUID reportId) {
        CurrentUser operator = operator();
        ProblemReport report = reports.findById(reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Problem report " + reportId + " not found."));
        if (!report.getVehicle().getCompany().getId().equals(operator.companyId())) {
            throw new ForbiddenException("The problem report is about another company's vehicle.");
        }
        reports.markRead(reportId, operator.userId());
    }

    private CurrentUser operator() {
        CurrentUser user = currentUser.currentUser();
        if (user.companyId() == null) {
            throw new ForbiddenException("Only operators of a company can see its problem reports.");
        }
        return user;
    }
}
