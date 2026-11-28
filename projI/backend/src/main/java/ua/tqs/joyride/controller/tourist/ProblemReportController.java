package ua.tqs.joyride.controller.tourist;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.tourist.ProblemReportRequest;
import ua.tqs.joyride.dto.tourist.ProblemReportResponse;
import ua.tqs.joyride.service.tourist.ProblemReportService;

/** Reporting a problem with the vehicle of a booking's trip (SCRUM-65), by the logged-in tourist. */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/bookings/{id}/problem-reports")
@PreAuthorize("hasRole('TOURIST')")
@Tag(name = "Problem reports", description = "Problems with vehicles, reported by the tourists who used them")
public class ProblemReportController {

    private final ProblemReportService reportService;

    public ProblemReportController(ProblemReportService reportService) {
        this.reportService = reportService;
    }

    @PostMapping
    @Operation(summary = "Report a problem with the vehicle of my completed booking",
            description = "The vehicle is the one of the booking's trip. A booking can be reported more than once, "
                    + "with no time limit. No maintenance ticket is opened: the company's operators decide (BR28).")
    @ApiResponse(responseCode = "201", description = "The report was saved")
    @ApiResponse(responseCode = "400", description = "No description, or one over 2000 characters; errors names the "
            + "field", content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
            schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Nobody is logged in",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Not a tourist, or the booking is another tourist's (BR28)",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No booking with this id",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "The booking is not COMPLETED, or its trip has no vehicle",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<ProblemReportResponse> report(@PathVariable UUID id,
            @Valid @RequestBody ProblemReportRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(reportService.report(id, request));
    }
}
