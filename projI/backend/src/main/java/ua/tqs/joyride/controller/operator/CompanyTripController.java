package ua.tqs.joyride.controller.operator;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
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
import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.dto.operator.TripRequest;
import ua.tqs.joyride.dto.operator.TripStateRequest;
import ua.tqs.joyride.dto.operator.TripTimesRequest;
import ua.tqs.joyride.service.operator.CompanyTripService;
import ua.tqs.joyride.service.operator.TripCancellationService;
import ua.tqs.joyride.service.operator.TripChangeService;
import ua.tqs.joyride.service.operator.TripProgressService;
import ua.tqs.joyride.service.operator.TripTimesService;

/**
 * Pre-planned trips of the logged-in operator's company: creating them (SCRUM-54), changing and cancelling them
 * (SCRUM-55), starting and ending them and correcting their actual times by hand (SCRUM-57). Tourists search trips at
 * {@code /api/v1/trips}.
 */
@RestController
@PreAuthorize("hasRole('OPERATOR')")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/company/trips")
@Tag(name = "Company trips", description = "Create and list the pre-planned trips of the operator's company")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an operator, or the trip or hub belongs to another company (BR3)",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
public class CompanyTripController {

    private final CompanyTripService tripService;
    private final TripChangeService changeService;
    private final TripCancellationService cancellationService;
    private final TripProgressService progressService;
    private final TripTimesService timesService;

    public CompanyTripController(CompanyTripService tripService, TripChangeService changeService,
            TripCancellationService cancellationService, TripProgressService progressService,
            TripTimesService timesService) {
        this.tripService = tripService;
        this.changeService = changeService;
        this.cancellationService = cancellationService;
        this.progressService = progressService;
        this.timesService = timesService;
    }

    @GetMapping
    @Operation(summary = "List the trips of the operator's company, soonest first")
    @ApiResponse(responseCode = "200", description = "The company's trips")
    public List<CompanyTripResponse> listTrips() {
        return tripService.listTrips();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a trip of the operator's company")
    @ApiResponse(responseCode = "200", description = "The trip")
    @ApiResponse(responseCode = "404", description = "No trip with this id")
    public CompanyTripResponse getTrip(@PathVariable UUID id) {
        return tripService.getTrip(id);
    }

    @PostMapping
    @Operation(summary = "Create a pre-planned trip in the operator's company",
            description = "The trip is SCHEDULED, without vehicle or driver: tourists don't see it until both are "
                    + "assigned.")
    @ApiResponse(responseCode = "201", description = "The trip was created; Location points to it")
    @ApiResponse(responseCode = "400", description = "Missing or invalid fields (e.g. a capacity or price of 0 or "
            + "less, or a route without a departure and an arrival point); errors names each field")
    @ApiResponse(responseCode = "404", description = "No hub with this id")
    @ApiResponse(responseCode = "422", description = "The scheduled end is not after the start, or the start is in "
            + "the past")
    public ResponseEntity<CompanyTripResponse> createTrip(@Valid @RequestBody TripRequest request) {
        CompanyTripResponse created = tripService.createTrip(request);
        return ApiResponses.created(created.id(), created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Change a scheduled trip of the operator's company (SCRUM-55)",
            description = "The trip stays SCHEDULED and its bookings keep their price. A new schedule keeps the "
                    + "bookings, lets their tourists cancel with a full refund and notifies them.")
    @ApiResponse(responseCode = "200", description = "The trip with its new details")
    @ApiResponse(responseCode = "400", description = "Missing or invalid fields; errors names each field")
    @ApiResponse(responseCode = "404", description = "No trip or hub with this id")
    @ApiResponse(responseCode = "422", description = "The trip is not scheduled, the schedule is invalid, the "
            + "capacity is lower than the seats booked, or the vehicle or driver is not free at the new time")
    public CompanyTripResponse changeTrip(@PathVariable UUID id, @Valid @RequestBody TripRequest request) {
        return changeService.changeTrip(id, request);
    }

    @PutMapping("/{id}/state")
    @Operation(summary = "Cancel, start or end a trip of the operator's company (SCRUM-55, SCRUM-57)",
            description = "CANCELLED cancels a scheduled trip: its vehicle and driver are freed; its bookings are "
                    + "cancelled, those paid online refunded in full, and every tourist is notified. IN_PROGRESS starts "
                    + "a scheduled trip that has a vehicle and a driver at the time given in at (now or in the past, not "
                    + "before the scheduled start): its vehicle is IN_USE and its unpaid bookings expire. COMPLETED ends "
                    + "a trip in progress at the time given in at (now or in the past, after its actual start): its "
                    + "vehicle and driver are free again and its paid bookings COMPLETED.")
    @ApiResponse(responseCode = "200", description = "The trip in its new state")
    @ApiResponse(responseCode = "400", description = "No state, or not a trip state")
    @ApiResponse(responseCode = "404", description = "No trip with this id")
    @ApiResponse(responseCode = "422", description = "The state is SCHEDULED, the trip is not in a state it can "
            + "leave this way, the time is missing, in the future or out of order, or the vehicle or driver is busy")
    public CompanyTripResponse changeTripState(@PathVariable UUID id, @Valid @RequestBody TripStateRequest request) {
        return switch (request.state()) {
            case IN_PROGRESS -> progressService.startTrip(id, request.at());
            case COMPLETED -> progressService.endTrip(id, request.at());
            default -> cancellationService.changeState(id, request.state());
        };
    }

    @PutMapping("/{id}/actual-times")
    @Operation(summary = "Correct the actual start or end of a trip of the operator's company (SCRUM-57)",
            description = "The start of a trip in progress; the start, the end or both of a trip that ended less than "
                    + "24 hours ago. A time left out stays as it was; the trip keeps its state, and the tourists who "
                    + "booked it are notified.")
    @ApiResponse(responseCode = "200", description = "The trip with its corrected times")
    @ApiResponse(responseCode = "404", description = "No trip with this id")
    @ApiResponse(responseCode = "422", description = "No time given; the trip is scheduled or cancelled; an end for a "
            + "trip in progress; a time in the future, before the scheduled start or out of order; or the correction "
            + "period has ended")
    public CompanyTripResponse correctTripTimes(@PathVariable UUID id, @RequestBody TripTimesRequest request) {
        return timesService.correctTimes(id, request);
    }
}
