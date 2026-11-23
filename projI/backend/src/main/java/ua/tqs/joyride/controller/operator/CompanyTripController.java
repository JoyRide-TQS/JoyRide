package ua.tqs.joyride.controller.operator;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.dto.operator.TripRequest;
import ua.tqs.joyride.service.operator.CompanyTripService;

/**
 * Pre-planned trips of the logged-in operator's company (SCRUM-54). Tourists search trips at {@code /api/v1/trips}.
 */
@RestController
@RequestMapping("/api/v1/company/trips")
@Tag(name = "Company trips", description = "Create and list the pre-planned trips of the operator's company")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an operator, or the trip or hub belongs to another company (BR3)",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class CompanyTripController {

    private final CompanyTripService tripService;

    public CompanyTripController(CompanyTripService tripService) {
        this.tripService = tripService;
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
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }
}
