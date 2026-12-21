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
import ua.tqs.joyride.dto.operator.VehicleRequest;
import ua.tqs.joyride.dto.operator.VehicleResponse;
import ua.tqs.joyride.dto.operator.VehicleStateRequest;
import ua.tqs.joyride.dto.operator.VehicleUpdateRequest;
import ua.tqs.joyride.service.operator.VehicleRegistrationService;
import ua.tqs.joyride.service.operator.VehicleService;

/**
 * The fleet of the logged-in operator's company: registering and editing vehicles (SCRUM-52) and their states
 * (SCRUM-51).
 */
@RestController
@PreAuthorize("hasRole('OPERATOR')")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/vehicles")
@Tag(name = "Vehicles", description = "The operator's fleet: registering and editing vehicles, and their states")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an operator, or the vehicle belongs to another company (BR3)",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
public class VehicleController {

    private final VehicleService vehicleService;
    private final VehicleRegistrationService registrationService;

    public VehicleController(VehicleService vehicleService, VehicleRegistrationService registrationService) {
        this.vehicleService = vehicleService;
        this.registrationService = registrationService;
    }

    @GetMapping
    @Operation(summary = "List the fleet of the operator's company, sorted by code, with each vehicle's state")
    @ApiResponse(responseCode = "200", description = "The company's vehicles")
    public List<VehicleResponse> listVehicles() {
        return vehicleService.listVehicles();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a vehicle of the operator's company")
    @ApiResponse(responseCode = "200", description = "The vehicle")
    @ApiResponse(responseCode = "404", description = "No vehicle with this id")
    public VehicleResponse getVehicle(@PathVariable UUID id) {
        return vehicleService.getVehicle(id);
    }

    @PostMapping
    @Operation(summary = "Register a vehicle in the operator's company",
            description = "The vehicle starts INACTIVE. Its code must be unique on the platform, ignoring case, and "
                    + "its hub must belong to the operator's company and have room for another vehicle (BR4).")
    @ApiResponse(responseCode = "201", description = "The vehicle was created; Location points to it")
    @ApiResponse(responseCode = "400", description = "Missing or invalid fields, such as an unknown licence category")
    @ApiResponse(responseCode = "404", description = "No hub with this id")
    @ApiResponse(responseCode = "409", description = "The code is already in use")
    @ApiResponse(responseCode = "422", description = "The hub is full (BR4)")
    public ResponseEntity<VehicleResponse> registerVehicle(@Valid @RequestBody VehicleRequest request) {
        VehicleResponse created = registrationService.register(request);
        return ApiResponses.created(created.id(), created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edit a vehicle of the operator's company",
            description = "Changes the energy type, licence category, seats, hub and description; the code, type, "
                    + "state and telemetry are not editable. A reserved or in-use vehicle keeps its hub, energy type "
                    + "and licence category, and a retired vehicle can't be edited. The seats must hold "
                    + "every scheduled trip of the vehicle, and their drivers must have the licence category.")
    @ApiResponse(responseCode = "200", description = "The vehicle with its new values")
    @ApiResponse(responseCode = "400", description = "Missing or invalid fields")
    @ApiResponse(responseCode = "404", description = "No vehicle or hub with this id")
    @ApiResponse(responseCode = "422", description = "The change breaks a rule; the detail says why")
    public VehicleResponse updateVehicle(@PathVariable UUID id, @Valid @RequestBody VehicleUpdateRequest request) {
        return registrationService.update(id, request);
    }

    @PutMapping("/{id}/state")
    @Operation(summary = "Change the state of a vehicle of the operator's company",
            description = "Activate (INACTIVE to AVAILABLE), deactivate (AVAILABLE to INACTIVE), return from "
                    + "maintenance (no open ticket) or retire (from INACTIVE, or from maintenance when not repairable), "
                    + "following the vehicle lifecycle. Only opening a maintenance ticket "
                    + "(POST /api/v1/maintenance-tickets) puts a vehicle into maintenance.")
    @ApiResponse(responseCode = "200", description = "The vehicle with its new state")
    @ApiResponse(responseCode = "400", description = "Missing or unknown state")
    @ApiResponse(responseCode = "404", description = "No vehicle with this id")
    @ApiResponse(responseCode = "422", description = "The lifecycle does not allow this change; the detail says why")
    public VehicleResponse changeState(@PathVariable UUID id, @Valid @RequestBody VehicleStateRequest request) {
        return vehicleService.changeState(id, request.state());
    }
}
