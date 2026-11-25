package ua.tqs.joyride.controller.admin;

import java.util.List;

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
import ua.tqs.joyride.dto.admin.OutageResponse;
import ua.tqs.joyride.dto.admin.SystemHealthResponse;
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
    @Operation(summary = "List the latest checks, oldest first",
        description = "The checks of the last hour (joyride.health.history-size, 120 at one every 30 seconds), for "
            + "the response-time chart. Kept in memory: they start again when the backend restarts, and work while "
            + "the database is down.")
    @ApiResponse(responseCode = "200", description = "The checks (possibly none yet)")
    public List<SystemHealthResponse> listHistory() {
        return health.history().stream().map(SystemHealthResponse::from).toList();
    }

    @GetMapping("/outages")
    @Operation(summary = "List the latest outages, newest first",
        description = "When each component went down and came back (at most 50). Needs the database.")
    @ApiResponse(responseCode = "200", description = "The outages (possibly none)")
    public List<OutageResponse> listOutages() {
        return outages.latest().stream().map(OutageResponse::from).toList();
    }
}
