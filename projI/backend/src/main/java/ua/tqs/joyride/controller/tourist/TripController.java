package ua.tqs.joyride.controller.tourist;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.tourist.TripDetailsResponse;
import ua.tqs.joyride.dto.tourist.TripFilterOptionsResponse;
import ua.tqs.joyride.dto.tourist.TripSearchFilters;
import ua.tqs.joyride.dto.tourist.TripSearchResponse;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.service.tourist.TripSearchService;

/**
 * Trips that tourists can search (SCRUM-58) and open to book (SCRUM-59).
 */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/trips")
@PreAuthorize("hasRole('TOURIST')")
@Tag(name = "Trips", description = "Trips that tourists can search and book")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not a tourist",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
public class TripController {

    /** A departure point is a hub name, at most as long as the database column (hub.name, VARCHAR(255)). */
    private static final int MAX_DEPARTURE_POINT_LENGTH = 255;

    private final TripSearchService tripSearchService;

    public TripController(TripSearchService tripSearchService) {
        this.tripSearchService = tripSearchService;
    }

    @GetMapping
    @Operation(summary = "Search available trips, soonest first",
            description = "Every filter is optional; without filters, all upcoming trips are listed. Cancelled and "
                    + "started trips, and trips less than 30 minutes from departure, are not offered (BR12). Full "
                    + "trips are listed with full = true. No match is an empty list, not an error.")
    @ApiResponse(responseCode = "200", description = "The matching trips (possibly none)")
    @ApiResponse(responseCode = "400", description = "A malformed or too long filter; the detail names it",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                    schema = @Schema(implementation = ProblemDetail.class)))
    public List<TripSearchResponse> searchTrips(
            @Parameter(description = "Day of departure, in Portuguese time", example = "2026-12-01")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Parameter(description = "Company that runs the trip")
            @RequestParam(required = false) UUID companyId,
            @Parameter(description = "Type of the trip's vehicle")
            @RequestParam(required = false) VehicleCategory vehicleType,
            @Parameter(description = "Name of the hub the trip leaves from, ignoring case", example = "Hub Centro")
            @RequestParam(required = false) @Size(max = MAX_DEPARTURE_POINT_LENGTH) String departurePoint) {
        return tripSearchService.search(new TripSearchFilters(date, companyId, vehicleType, departurePoint));
    }

    @GetMapping("/filter-options")
    @Operation(summary = "Choices of the trip search filters",
            description = "Every departure point (hub names, each with the addresses of the hubs with that name), "
                    + "company and vehicle type on the platform, by name, with or without trips at the moment: "
                    + "choosing one without trips finds none. Deactivated companies and their hubs are left out.")
    @ApiResponse(responseCode = "200", description = "The choices (possibly none)")
    public TripFilterOptionsResponse filterOptions() {
        return tripSearchService.filterOptions();
    }

    @GetMapping("/{id}")
    @Operation(summary = "One trip, for its booking page",
            description = "The trip whatever its state, with the seats left (BR11, BR15), the most seats one person "
                    + "may book on it (maxSeatsPerPerson, BR33) and whether it can still be booked (bookable: "
                    + "scheduled, not started and with at least its company's booking cutoff left before it departs, "
                    + "BR12), that cutoff (bookingCutoffMinutes, 30 unless the company set another) and how long "
                    + "its company holds the seats of an unpaid booking (paymentHoldMinutes, BR15, 15 unless the "
                    + "company set another).")
    @ApiResponse(responseCode = "200", description = "The trip")
    @ApiResponse(responseCode = "404", description = "No such trip",
            content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON,
                    schema = @Schema(implementation = ProblemDetail.class)))
    public TripDetailsResponse getTrip(@PathVariable UUID id) {
        return tripSearchService.getTrip(id);
    }
}
