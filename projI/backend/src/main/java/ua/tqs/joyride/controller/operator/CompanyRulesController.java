package ua.tqs.joyride.controller.operator;

import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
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
import ua.tqs.joyride.dto.operator.CompanyRulesRequest;
import ua.tqs.joyride.dto.operator.CompanyRulesResponse;
import ua.tqs.joyride.service.operator.CompanyRulesService;

@RestController
@PreAuthorize("hasRole('OPERATOR')")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@RequestMapping("/api/v1/company/rules")
@Tag(name = "Rules of use", description = "Trip durations, booking cutoff, payment hold time, minimum energy level "
        + "and turnaround gap of the operator's company")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an operator",
        content = @Content(mediaType = OpenApiConfig.PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
public class CompanyRulesController {

    private final CompanyRulesService rulesService;

    public CompanyRulesController(CompanyRulesService rulesService) {
        this.rulesService = rulesService;
    }

    @GetMapping
    @Operation(summary = "The rules of use of the operator's company; the platform's defaults until it saves its own")
    @ApiResponse(responseCode = "200", description = "The rules")
    public CompanyRulesResponse rules() {
        return rulesService.mine();
    }

    @PutMapping
    @Operation(summary = "Save the rules of use of the operator's company",
            description = "They apply to what is created after: new trips and changes of their schedule, new "
                    + "bookings and new assignments. Existing trips and bookings keep theirs.")
    @ApiResponse(responseCode = "200", description = "The saved rules")
    @ApiResponse(responseCode = "400", description = "A missing or invalid value, or a minimum duration above the "
            + "maximum; errors names each field")
    public CompanyRulesResponse saveRules(@Valid @RequestBody CompanyRulesRequest request) {
        return rulesService.saveMine(request);
    }
}
