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

import ua.tqs.joyride.dto.operator.DriverRequest;
import ua.tqs.joyride.dto.operator.DriverResponse;
import ua.tqs.joyride.service.operator.DriverService;

/**
 * Drivers of the logged-in operator's company (SCRUM-53). Drivers have no account on the platform.
 */
@RestController
@RequestMapping("/api/v1/drivers")
@Tag(name = "Drivers", description = "Register the drivers of the operator's company")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an operator, or the driver belongs to another company (BR3)",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class DriverController {

    private final DriverService driverService;

    public DriverController(DriverService driverService) {
        this.driverService = driverService;
    }

    @GetMapping
    @Operation(summary = "List the drivers of the operator's company, sorted by last name, then first name")
    @ApiResponse(responseCode = "200", description = "The company's drivers; licenceExpired marks expired licences")
    public List<DriverResponse> listDrivers() {
        return driverService.listDrivers();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a driver of the operator's company")
    @ApiResponse(responseCode = "200", description = "The driver")
    @ApiResponse(responseCode = "404", description = "No driver with this id")
    public DriverResponse getDriver(@PathVariable UUID id) {
        return driverService.getDriver(id);
    }

    @PostMapping
    @Operation(summary = "Register a driver in the operator's company; no account or credentials are created")
    @ApiResponse(responseCode = "201", description = "The driver was created; Location points to it")
    @ApiResponse(responseCode = "400", description = "Missing or invalid fields, e.g. a licence category outside "
            + "the platform's list; errors names each field")
    @ApiResponse(responseCode = "409", description = "The licence number is already registered in the company (BR34)")
    @ApiResponse(responseCode = "422", description = "The licence has expired (BR34)")
    public ResponseEntity<DriverResponse> registerDriver(@Valid @RequestBody DriverRequest request) {
        DriverResponse created = driverService.registerDriver(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }
}
