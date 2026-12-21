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
import ua.tqs.joyride.dto.operator.HubRequest;
import ua.tqs.joyride.dto.operator.HubResponse;
import ua.tqs.joyride.service.operator.HubService;

/**
 * Hubs of the logged-in operator's company (SCRUM-50).
 */
@RestController
@PreAuthorize("hasRole('OPERATOR')")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/hubs")
@Tag(name = "Hubs", description = "Register and edit the hubs of the operator's company")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an operator, or the hub belongs to another company (BR3)",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
public class HubController {

    private final HubService hubService;

    public HubController(HubService hubService) {
        this.hubService = hubService;
    }

    @GetMapping
    @Operation(summary = "List the hubs of the operator's company, sorted by name")
    @ApiResponse(responseCode = "200", description = "The company's hubs")
    public List<HubResponse> listHubs() {
        return hubService.listHubs();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a hub of the operator's company")
    @ApiResponse(responseCode = "200", description = "The hub")
    @ApiResponse(responseCode = "404", description = "No hub with this id")
    public HubResponse getHub(@PathVariable UUID id) {
        return hubService.getHub(id);
    }

    @PostMapping
    @Operation(summary = "Register a hub in the operator's company")
    @ApiResponse(responseCode = "201", description = "The hub was created; Location points to it")
    @ApiResponse(responseCode = "400", description = "Invalid or missing fields")
    @ApiResponse(responseCode = "409", description = "The company already has a hub with this name")
    @ApiResponse(responseCode = "422", description = "Opening time equal to closing time (BR31)")
    public ResponseEntity<HubResponse> createHub(@Valid @RequestBody HubRequest request) {
        HubResponse created = hubService.createHub(request);
        return ApiResponses.created(created.id(), created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edit a hub of the operator's company")
    @ApiResponse(responseCode = "200", description = "The hub with its new values")
    @ApiResponse(responseCode = "400", description = "Invalid or missing fields")
    @ApiResponse(responseCode = "404", description = "No hub with this id")
    @ApiResponse(responseCode = "409", description = "Another hub of the company has this name")
    @ApiResponse(responseCode = "422", description = "Opening time equal to closing time (BR31), or a maximum "
            + "below the vehicles already in the hub (BR4)")
    public HubResponse updateHub(@PathVariable UUID id, @Valid @RequestBody HubRequest request) {
        return hubService.updateHub(id, request);
    }
}
