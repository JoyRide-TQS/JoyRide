package ua.tqs.joyride.controller.tourist;

import java.util.UUID;

import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.tourist.CancellationResponse;
import ua.tqs.joyride.service.tourist.CancellationService;

/**
 * Cancelling bookings and itineraries (SCRUM-61), by the logged-in tourist. A cancellation is a resource of the
 * booking (or itinerary) it cancels; the booking itself is kept, as {@code CANCELLED}.
 */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('TOURIST')")
@Tag(name = "Cancellations", description = "Cancelling bookings and itineraries, with their refund")
@ApiResponse(responseCode = "200", description = "Cancelled: each booking and what it gives back")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not a tourist",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "422", description = "Cannot be cancelled (e.g. already CANCELLED, COMPLETED, or the "
        + "trip already started); the detail says why",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                schema = @Schema(implementation = ProblemDetail.class)))
public class CancellationController {

    private final CancellationService cancellationService;

    public CancellationController(CancellationService cancellationService) {
        this.cancellationService = cancellationService;
    }

    @PostMapping("/bookings/{id}/cancellation")
    @Operation(summary = "Cancel my booking",
            description = "Cancels a booking of a single trip, or one trip of an itinerary (its other trips are "
                    + "kept). Unpaid (PENDING_PAYMENT): no refund, and its seats are released. Paid (CONFIRMED): "
                    + "refunded to the card by the time left before the trip (BR16): 100% from 24h, 50% from 2h, "
                    + "nothing after (in full when the operator rescheduled the trip), rounded down to the cent, "
                    + "never more than was paid (BR27). The refund is sent to the card once the cancellation is "
                    + "saved, and sent again later if the payment provider is unreachable.")
    @ApiResponse(responseCode = "404", description = "No such booking among the tourist's own",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public CancellationResponse cancelBooking(@PathVariable UUID id) {
        return cancellationService.cancelBooking(id);
    }

    @PostMapping("/itineraries/{id}/cancellation")
    @Operation(summary = "Cancel my whole itinerary",
            description = "Cancels every trip of a BOOKED itinerary not cancelled or expired yet, each refunded by "
                    + "its own time before the trip (BR16); the itinerary becomes CANCELLED. Refused once the "
                    + "itinerary is under way (a trip started or is over): its trips still ahead are cancelled one "
                    + "by one.")
    @ApiResponse(responseCode = "404", description = "No such itinerary among the tourist's own",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public CancellationResponse cancelItinerary(@PathVariable UUID id) {
        return cancellationService.cancelItinerary(id);
    }
}
