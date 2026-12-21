package ua.tqs.joyride.controller.tourist;

import java.util.UUID;

import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.controller.ApiResponses;
import ua.tqs.joyride.dto.tourist.ItineraryRequest;
import ua.tqs.joyride.dto.tourist.ItineraryResponse;
import ua.tqs.joyride.dto.tourist.ItineraryTripRequest;
import ua.tqs.joyride.service.tourist.ItineraryService;

/**
 * Itineraries of the logged-in tourist (SCRUM-60): the one being built ({@code /draft}) and booked ones. The draft
 * has one group size for all its trips, which can come from several companies.
 */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping(ItineraryController.ITINERARIES)
@PreAuthorize("hasRole('TOURIST')")
@Tag(name = "Itineraries", description = "Trips, from one or several companies, that tourists build and book together")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not a tourist",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
public class ItineraryController {

    static final String ITINERARIES = "/api/v1/itineraries";

    private final ItineraryService itineraryService;

    public ItineraryController(ItineraryService itineraryService) {
        this.itineraryService = itineraryService;
    }

    @PostMapping
    @Operation(summary = "Start an itinerary",
            description = "Starts the tourist's draft for a group of seats, booked on every trip. A tourist builds "
                    + "one itinerary at a time; they can start a new one while a booked one waits for payment.")
    @ApiResponse(responseCode = "201", description = "The draft; its address is in the Location header")
    @ApiResponse(responseCode = "400", description = "Fewer than 1 seat",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "The tourist is already building an itinerary",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<ItineraryResponse> start(@Valid @RequestBody ItineraryRequest request) {
        return created(itineraryService.start(request.seats()));
    }

    @GetMapping("/draft")
    @Operation(summary = "The itinerary I am building",
            description = "Its trips in chronological order, each with its availability: a trip cancelled, closed "
                    + "(started or leaving in less than 30 minutes) or without seats for the group after it was "
                    + "added blocks the booking until it is substituted or removed, or the itinerary discarded.")
    @ApiResponse(responseCode = "200", description = "The draft")
    @ApiResponse(responseCode = "404", description = "The tourist is not building an itinerary",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ItineraryResponse getDraft() {
        return itineraryService.getDraft();
    }

    @PatchMapping("/draft")
    @Operation(summary = "Change the number of seats of my itinerary",
            description = "The new group must fit every trip that can still be booked: seats left (BR11) and the "
                    + "limit per person of its vehicle type (BR33).")
    @ApiResponse(responseCode = "200", description = "The changed draft")
    @ApiResponse(responseCode = "400", description = "Fewer than 1 seat",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "The tourist is not building an itinerary",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "The group does not fit a trip; the detail says which",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ItineraryResponse changeSeats(@Valid @RequestBody ItineraryRequest request) {
        return itineraryService.changeSeats(request.seats());
    }

    @DeleteMapping("/draft")
    @Operation(summary = "Discard the itinerary I am building")
    @ApiResponse(responseCode = "204", description = "Discarded")
    @ApiResponse(responseCode = "404", description = "The tourist is not building an itinerary",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<Void> discard() {
        itineraryService.discard();
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/draft/trips")
    @Operation(summary = "Add a trip to my itinerary",
            description = "The trip must be bookable (BR12) and fit the group (BR11, BR33). With the other trips it "
                    + "must not overlap and leave at least 15 minutes between trips; at most 10 trips within 5 days "
                    + "(BR13).")
    @ApiResponse(responseCode = "200", description = "The changed draft")
    @ApiResponse(responseCode = "400", description = "Missing trip",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such trip, or the tourist is not building an itinerary",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "A rule refuses the trip; the detail says which",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ItineraryResponse addTrip(@Valid @RequestBody ItineraryTripRequest request) {
        return itineraryService.addTrip(request.tripId());
    }

    @PutMapping("/draft/trips/{tripId}")
    @Operation(summary = "Substitute a trip of my itinerary",
            description = "Puts the trip of the body in place of this one, in one step: the substitute is checked "
                    + "as when adding it, against the other trips. When it is refused, the itinerary does not change.")
    @ApiResponse(responseCode = "200", description = "The changed draft")
    @ApiResponse(responseCode = "400", description = "Missing trip",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such trip in the draft, or no such substitute",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "A rule refuses the substitute; the detail says which",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ItineraryResponse substituteTrip(@PathVariable UUID tripId,
            @Valid @RequestBody ItineraryTripRequest request) {
        return itineraryService.substituteTrip(tripId, request.tripId());
    }

    @DeleteMapping("/draft/trips/{tripId}")
    @Operation(summary = "Remove a trip from my itinerary")
    @ApiResponse(responseCode = "200", description = "The changed draft")
    @ApiResponse(responseCode = "404", description = "No such trip in the draft",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ItineraryResponse removeTrip(@PathVariable UUID tripId) {
        return itineraryService.removeTrip(tripId);
    }

    @PostMapping("/draft/bookings")
    @Operation(summary = "Book my itinerary",
            description = "All or nothing (BR14): one unpaid booking (PENDING_PAYMENT) per trip for the group, each "
                    + "with its company's time to pay (BR15), and the itinerary becomes BOOKED; or, when any trip "
                    + "cannot be booked (BR11, BR12, BR33, an unpaid booking already on it), no booking at all.")
    @ApiResponse(responseCode = "201", description = "The booked itinerary; its address is in the Location header")
    @ApiResponse(responseCode = "404", description = "The tourist is not building an itinerary",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "A trip cannot be booked; the detail names it and says why",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<ItineraryResponse> book() {
        return created(itineraryService.book());
    }

    @GetMapping("/{id}")
    @Operation(summary = "One of my itineraries")
    @ApiResponse(responseCode = "200", description = "The itinerary")
    @ApiResponse(responseCode = "404", description = "No such itinerary among the tourist's own",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ItineraryResponse getItinerary(@PathVariable UUID id) {
        return itineraryService.getItinerary(id);
    }

    private static ResponseEntity<ItineraryResponse> created(ItineraryResponse itinerary) {
        return ApiResponses.createdAt(ITINERARIES, itinerary.id(), itinerary);
    }
}
