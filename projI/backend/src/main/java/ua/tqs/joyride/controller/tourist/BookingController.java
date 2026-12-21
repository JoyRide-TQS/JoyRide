package ua.tqs.joyride.controller.tourist;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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
import ua.tqs.joyride.dto.tourist.BookingDetailsResponse;
import ua.tqs.joyride.dto.tourist.BookingRequest;
import ua.tqs.joyride.dto.tourist.BookingResponse;
import ua.tqs.joyride.dto.tourist.BookingSeatsRequest;
import ua.tqs.joyride.entity.tourist.BookingState;
import ua.tqs.joyride.service.tourist.BookingService;

/**
 * Bookings of seats on trips (SCRUM-59), by the logged-in tourist.
 */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/bookings")
@PreAuthorize("hasRole('TOURIST')")
@Tag(name = "Bookings", description = "Seats tourists book on trips")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not a tourist",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping
    @Operation(summary = "Book seats on a trip",
            description = "Creates an unpaid booking (PENDING_PAYMENT) priced at seats times the trip's price. The "
                    + "tourist has until expiresAt to pay it, its company's time to pay (15 minutes unless the "
                    + "company set another); then it expires and its seats are released (BR15). Refused when the "
                    + "trip has fewer seats left (BR11), is inside its company's booking cutoff (BR12), the "
                    + "tourist would hold more seats than the vehicle type allows per person (BR33), or already has "
                    + "an unpaid booking on the trip (add seats to it instead).")
    @ApiResponse(responseCode = "201", description = "The booking; its address is in the Location header")
    @ApiResponse(responseCode = "400", description = "Missing trip or fewer than 1 seat",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such trip",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "A booking rule refuses it; the detail says which",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<BookingResponse> book(@Valid @RequestBody BookingRequest request) {
        BookingResponse booking = bookingService.book(request);
        return ApiResponses.createdAt("/api/v1/bookings", booking.id(), booking);
    }

    @GetMapping
    @Operation(summary = "My bookings",
            description = "The tourist's own bookings, newest first, each with its trip and the itinerary it was "
                    + "booked with (paid together, BR25). With status=PENDING_PAYMENT, the cart: the unpaid bookings "
                    + "still within their time to pay (an unpaid booking past it is EXPIRED, BR15).")
    @ApiResponse(responseCode = "200", description = "The bookings")
    @ApiResponse(responseCode = "400", description = "Unknown status",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public List<BookingDetailsResponse> listMine(@RequestParam(required = false) BookingState status) {
        return bookingService.listMine(status);
    }

    @GetMapping("/{id}")
    @Operation(summary = "One of my bookings",
            description = "An unpaid booking whose time to pay is over is EXPIRED (BR15).")
    @ApiResponse(responseCode = "200", description = "The booking")
    @ApiResponse(responseCode = "404", description = "No such booking among the tourist's own",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public BookingResponse getBooking(@PathVariable UUID id) {
        return bookingService.getBooking(id);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Add seats to my unpaid booking",
            description = "seats is the new total, higher than the current one. The price is recalculated; the time "
                    + "to pay does not restart. The added seats must be left on the trip (BR11) and within the limit "
                    + "per person (BR33). A paid booking cannot change: cancel it and book again.")
    @ApiResponse(responseCode = "200", description = "The changed booking")
    @ApiResponse(responseCode = "400", description = "Fewer than 1 seat",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No such booking among the tourist's own",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "A booking rule refuses it; the detail says which",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    public BookingResponse addSeats(@PathVariable UUID id, @Valid @RequestBody BookingSeatsRequest request) {
        return bookingService.addSeats(id, request.seats());
    }
}
