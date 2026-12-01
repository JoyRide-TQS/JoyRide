package ua.tqs.joyride.controller.operator;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.operator.CompanyProblemReportResponse;
import ua.tqs.joyride.service.operator.CompanyProblemReportService;

/** The problems tourists reported with the vehicles of the operator's company (SCRUM-65). */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/problem-reports")
@PreAuthorize("hasRole('OPERATOR')")
@Tag(name = "Problem reports")
public class CompanyProblemReportController {

    private final CompanyProblemReportService reportService;

    public CompanyProblemReportController(CompanyProblemReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping
    @Operation(summary = "List the problems reported with my company's vehicles, newest first",
            description = "Each with the vehicle, the trip and the booking's code; nothing says who the tourist is.")
    @ApiResponse(responseCode = "200", description = "The reports (possibly none)")
    @ApiResponse(responseCode = "401", description = "Nobody is logged in",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Not an operator, or one without a company",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public List<CompanyProblemReportResponse> listReports() {
        return reportService.list();
    }

    @PutMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Mark a report as read by me",
            description = "Only for the logged-in operator. Marking it again changes nothing.")
    @ApiResponse(responseCode = "204", description = "Read")
    @ApiResponse(responseCode = "401", description = "Nobody is logged in",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Not an operator, or the report is another company's (BR3)",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No report with this id",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public void markRead(@PathVariable UUID id) {
        reportService.markRead(id);
    }
}
