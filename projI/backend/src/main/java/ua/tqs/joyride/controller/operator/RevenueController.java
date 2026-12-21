package ua.tqs.joyride.controller.operator;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.operator.RevenueResponse;
import ua.tqs.joyride.service.operator.RevenueService;

@RestController
@PreAuthorize("hasRole('OPERATOR')")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/companies/{companyId}/revenue")
@Tag(name = "Revenue dashboard", description = "A company's revenue by day, trip and vehicle")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an operator of this company",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
public class RevenueController {

    private final RevenueService revenueService;

    public RevenueController(RevenueService revenueService) {
        this.revenueService = revenueService;
    }

    @GetMapping
    @Operation(summary = "The company's revenue in a period",
            description = "The company's part of the payments confirmed in the period (only its own trips' share of an "
                    + "itinerary) minus the refunds made in it, each on its own day in Lisbon time: in total, by day, "
                    + "by trip and by vehicle. Bookings not paid, or paid too late and given back, never count. "
                    + "Without dates, the last 30 days up to today.")
    @ApiResponse(responseCode = "200", description = "The revenue (total 0.00 and empty lists when there is none)")
    @ApiResponse(responseCode = "400", description = "A date that is not YYYY-MM-DD",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "The start date is after the end date",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                    schema = @Schema(implementation = ProblemDetail.class)))
    public RevenueResponse revenue(
            @PathVariable UUID companyId,
            @Parameter(description = "First day, included (Lisbon time); 29 days before the end by default",
                    example = "2026-11-02")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(description = "Last day, included (Lisbon time); today by default", example = "2026-12-01")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return revenueService.revenue(companyId, from, to);
    }
}
