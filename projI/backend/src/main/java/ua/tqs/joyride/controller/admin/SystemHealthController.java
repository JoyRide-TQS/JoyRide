package ua.tqs.joyride.controller.admin;

import java.util.List;

import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.admin.HealthHistoryResponse;
import ua.tqs.joyride.dto.admin.OutageResponse;
import ua.tqs.joyride.dto.admin.SystemHealthResponse;
import ua.tqs.joyride.service.health.HistoryWindow;
import ua.tqs.joyride.service.health.OutageHistory;
import ua.tqs.joyride.service.health.SystemHealthService;

/**
 * The health of the platform's components, for admins (SCRUM-46). The public {@code /actuator/health} only says UP or
 * DOWN.
 */
@RestController
@RequestMapping("/api/v1/system-health")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@Tag(name = "System health (admin)", description = "Whether each component of the platform is up, and its outages")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an admin",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class SystemHealthController {

    private final SystemHealthService health;
    private final OutageHistory outages;

    public SystemHealthController(SystemHealthService health, OutageHistory outages) {
        this.health = health;
        this.outages = outages;
    }

    @GetMapping
    @Operation(summary = "Get the status of every component",
        description = "The result of the last check, made every joyride.health.check-interval (30 seconds); checked "
            + "again now when it is that old. Works while the database is down.")
    @ApiResponse(responseCode = "200", description = "The overall status and each component's")
    public SystemHealthResponse getSystemHealth() {
        return SystemHealthResponse.from(health.current());
    }

    @GetMapping("/history")
    @Operation(summary = "Get the response times and statuses of a window, in 120 intervals",
        description = "HOUR (the default), DAY or WEEK, up to now, in 120 equal intervals, oldest first: per component, "
            + "its average and slowest response time and its worst status. The checks are kept in memory for 7 days: "
            + "they start again when the backend restarts, and they work while the database is down.")
    @ApiResponse(responseCode = "200", description = "The intervals; those without checks have no components")
    @ApiResponse(responseCode = "400", description = "A window that is not HOUR, DAY or WEEK")
    public HealthHistoryResponse getHistory(@RequestParam(defaultValue = "HOUR") HistoryWindow window) {
        return HealthHistoryResponse.from(health.history(window));
    }

    @GetMapping("/outages")
    @Operation(summary = "List the outages of a window, newest first",
        description = "HOUR (the default), DAY or WEEK, up to now: the outages still going on or that ended in it (at "
            + "most 200). Needs the database.")
    @ApiResponse(responseCode = "200", description = "The outages (possibly none)")
    @ApiResponse(responseCode = "400", description = "A window that is not HOUR, DAY or WEEK")
    public List<OutageResponse> listOutages(@RequestParam(defaultValue = "HOUR") HistoryWindow window) {
        return outages.of(window).stream().map(OutageResponse::from).toList();
    }
}
