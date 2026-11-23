package ua.tqs.joyride.controller;

import java.util.List;

import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import ua.tqs.joyride.dto.NotificationResponse;
import ua.tqs.joyride.service.NotificationService;

/**
 * The logged-in user's in-app notifications (SCRUM-55).
 */
@RestController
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
            content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(implementation = ProblemDetail.class)))
    public List<NotificationResponse> listNotifications() {
        return notificationService.listMine();
    }
}
