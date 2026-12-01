package ua.tqs.joyride.controller.operator;

import java.util.List;

import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.operator.VehicleOptionResponse;
import ua.tqs.joyride.service.operator.VehicleOptionService;

/**
 * The choices of the operator's vehicle form (SCRUM-52): vehicle types, energy types and licence categories, each
 * with the value the vehicle API takes and the label the web UI shows.
 */
@RestController
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('OPERATOR')")
@Tag(name = "Vehicle options", description = "The choices of the vehicle form: types, energy types and licences")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an operator",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
public class VehicleOptionController {

    private final VehicleOptionService options;

    public VehicleOptionController(VehicleOptionService options) {
        this.options = options;
    }

    @GetMapping("/vehicle-types")
    @Operation(summary = "List the vehicle types of the platform")
    @ApiResponse(responseCode = "200", description = "The vehicle types, in the platform's order")
    public List<VehicleOptionResponse> listVehicleTypes() {
        return options.vehicleTypes();
    }

    @GetMapping("/energy-types")
    @Operation(summary = "List the energy types a vehicle can have")
    @ApiResponse(responseCode = "200", description = "The energy types")
    public List<VehicleOptionResponse> listEnergyTypes() {
        return options.energyTypes();
    }

    @GetMapping("/licence-categories")
    @Operation(summary = "List the driving licence categories a vehicle can require",
            description = "The Portuguese licence classes, in their order, plus a boat licence.")
    @ApiResponse(responseCode = "200", description = "The licence categories")
    public List<VehicleOptionResponse> listLicenceCategories() {
        return options.licenceCategories();
    }
}
