package ua.tqs.joyride.controller.operator;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
import jakarta.validation.Valid;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.dto.operator.DriverResponse;
import ua.tqs.joyride.dto.operator.TripAssignmentRequest;
import ua.tqs.joyride.dto.operator.VehicleResponse;
import ua.tqs.joyride.service.operator.TripAssignmentService;

/**
 * Assigning a vehicle and a driver to a trip of the operator's company, and the options to choose from (SCRUM-56).
 */
@RestController
@PreAuthorize("hasRole('OPERATOR')")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/company/trips/{id}")
@Tag(name = "Trip assignment", description = "Assign a vehicle and a driver to a trip of the operator's company")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an operator, or the trip, vehicle or driver belongs to another "
        + "company (BR3)",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "404", description = "No trip, vehicle or driver with this id",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
public class TripAssignmentController {

    private final TripAssignmentService assignmentService;

    public TripAssignmentController(TripAssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @PutMapping("/assignment")
    @Operation(summary = "Assign or replace the vehicle, the driver or both of a scheduled trip",
            description = "What is left out stays as it is. The vehicle must be AVAILABLE, or RESERVED for trips that "
                    + "don't overlap this one; have the minimum energy level, enough seats for the trip and be at its "
                    + "departure hub. The driver must hold the vehicle's licence category, valid until the trip ends, "
                    + "and have no overlapping trip. The vehicle becomes RESERVED; a replaced vehicle is AVAILABLE "
                    + "again unless it has other scheduled trips. Tourists see the trip once it has both.")
    @ApiResponse(responseCode = "200", description = "The trip with its vehicle and driver")
    @ApiResponse(responseCode = "400", description = "Neither a vehicle nor a driver")
    @ApiResponse(responseCode = "422", description = "The trip is not scheduled, or the vehicle or driver breaks an "
            + "assignment rule; the detail says which")
    public CompanyTripResponse assign(@PathVariable UUID id, @Valid @RequestBody TripAssignmentRequest request) {
        return assignmentService.assign(id, request);
    }

    @GetMapping("/assignable-vehicles")
    @Operation(summary = "List the company's vehicles that can be assigned to a scheduled trip",
            description = "Only those that meet every rule, by code; with a driver, only those they can drive.")
    @ApiResponse(responseCode = "200", description = "The vehicles that fit the trip")
    @ApiResponse(responseCode = "422", description = "The trip is not scheduled")
    public List<VehicleResponse> assignableVehicles(@PathVariable UUID id,
            @Parameter(description = "The driver chosen; by default, the trip's driver, if any")
            @RequestParam(required = false) UUID driverId) {
        return assignmentService.assignableVehicles(id, driverId);
    }

    @GetMapping("/assignable-drivers")
    @Operation(summary = "List the company's drivers that can be assigned to a scheduled trip",
            description = "Only those that meet every rule, by last then first name; with a vehicle, only those who "
                    + "can drive it.")
    @ApiResponse(responseCode = "200", description = "The drivers that fit the trip")
    @ApiResponse(responseCode = "422", description = "The trip is not scheduled")
    public List<DriverResponse> assignableDrivers(@PathVariable UUID id,
            @Parameter(description = "The vehicle chosen; by default, the trip's vehicle, if any")
            @RequestParam(required = false) UUID vehicleId) {
        return assignmentService.assignableDrivers(id, vehicleId);
    }
}
