package ua.tqs.joyride.controller.operator;

import java.util.UUID;

import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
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
import ua.tqs.joyride.dto.operator.OperatorDashboardResponse;
import ua.tqs.joyride.service.operator.OperatorDashboardService;

@RestController
@PreAuthorize("hasRole('OPERATOR')")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/company/dashboard")
@Tag(name = "Operator dashboard", description = "The vehicles, today's and future trips and active maintenance "
        + "tickets of the operator's company")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an operator, or the hub belongs to another company",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
public class OperatorDashboardController {

    private final OperatorDashboardService dashboardService;

    public OperatorDashboardController(OperatorDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    @Operation(summary = "The dashboard of the operator's company, as it is now",
            description = "Vehicle counts per state, the vehicles, the trips of today (platform time zone) in every "
                    + "state, the SCHEDULED trips from tomorrow on, and the OPEN, ASSIGNED and IN_PROGRESS tickets.")
    @ApiResponse(responseCode = "200", description = "The dashboard")
    @ApiResponse(responseCode = "400", description = "A hubId that is not a UUID")
    @ApiResponse(responseCode = "404", description = "No hub with this id")
    public OperatorDashboardResponse dashboard(
            @Parameter(description = "Only the data of this hub: its vehicles, the trips that depart from it and the "
                    + "tickets of its vehicles")
            @RequestParam(name = "hubId", required = false) UUID hubId,
            @Parameter(description = "Also list the RETIRED vehicles (they are always counted)")
            @RequestParam(name = "includeRetired", defaultValue = "false") boolean includeRetired) {
        return dashboardService.dashboard(hubId, includeRetired);
    }
}
