package ua.tqs.joyride.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.NotificationResponse;
import ua.tqs.joyride.service.NotificationService;

/**
 * The logged-in user's in-app notifications (SCRUM-55).
 */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications", description = "What the platform tells the logged-in user")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    @Operation(summary = "List the logged-in user's notifications, newest first")
    @ApiResponse(responseCode = "200", description = "The notifications (possibly none)")
    @ApiResponse(responseCode = "401", description = "Nobody is logged in",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                    schema = @Schema(implementation = ProblemDetail.class)))
    public List<NotificationResponse> listNotifications() {
        return notificationService.listMine();
    }

    @PutMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Mark my notification as read", description = "Marking it again changes nothing.")
    @ApiResponse(responseCode = "204", description = "Read")
    @ApiResponse(responseCode = "401", description = "Nobody is logged in",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such notification among the user's own",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                    schema = @Schema(implementation = ProblemDetail.class)))
    public void markRead(@PathVariable UUID id) {
        notificationService.markRead(id);
    }
}
