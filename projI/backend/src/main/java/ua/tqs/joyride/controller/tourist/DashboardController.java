package ua.tqs.joyride.controller.tourist;

import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.tourist.TouristDashboardResponse;
import ua.tqs.joyride.service.tourist.DashboardService;

/**
 * The logged-in tourist's dashboard (SCRUM-68).
 */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/dashboard")
@PreAuthorize("hasRole('TOURIST')")
@Tag(name = "Dashboard", description = "The tourist's bookings, payments and charges")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    @Operation(summary = "My dashboard",
            description = "Two parts. bookings: the paid trips the tourist will take (active: CONFIRMED, soonest "
                    + "first) and took (past: COMPLETED, most recent first), each with its share of the payment that "
                    + "paid it, whether it can be cancelled now and what that would give back (BR16), and the "
                    + "itineraries they belong to, with whether each can be cancelled whole; unpaid bookings stay in "
                    + "the cart and cancelled or expired ones are not listed. charges: the payments that went through "
                    + "and every recorded refund, newest first, with the total paid, refunded and spent (paid minus "
                    + "refunded). A tourist with nothing gets empty lists and zero totals.")
    @ApiResponse(responseCode = "200", description = "The dashboard")
    @ApiResponse(responseCode = "401", description = "Nobody is logged in",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Not a tourist",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public TouristDashboardResponse getDashboard() {
        return dashboardService.dashboard();
    }
}
