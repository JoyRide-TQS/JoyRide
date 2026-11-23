package ua.tqs.joyride.controller.admin;

import java.net.URI;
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
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.admin.CompanyRegistrationRequest;
import ua.tqs.joyride.dto.admin.CompanyRequest;
import ua.tqs.joyride.dto.admin.CompanyResponse;
import ua.tqs.joyride.dto.admin.CompanyStatusRequest;
import ua.tqs.joyride.service.admin.CompanyAdminService;

/**
 * Companies of the platform, managed by admins (SCRUM-48).
 */
@RestController
@RequestMapping("/api/v1/companies")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@Tag(name = "Companies (admin)", description = "Register companies with their first operator, edit and deactivate them")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an admin",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class CompanyController {

    private final CompanyAdminService companyService;

    public CompanyController(CompanyAdminService companyService) {
        this.companyService = companyService;
    }

    @GetMapping
    @Operation(summary = "List every company, by name")
    @ApiResponse(responseCode = "200", description = "The companies")
    public List<CompanyResponse> listCompanies() {
        return companyService.listCompanies();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a company")
    @ApiResponse(responseCode = "200", description = "The company")
    @ApiResponse(responseCode = "404", description = "No company with this id")
    public CompanyResponse getCompany(@PathVariable UUID id) {
        return companyService.getCompany(id);
    }

    @PostMapping
    @Operation(summary = "Register a company with its first operator",
        description = "Creates the company and its operator's account in Keycloak (role OPERATOR, linked to the "
            + "company). The operator logs in with the temporary password and must change it. Both are created, "
            + "or neither is.")
    @ApiResponse(responseCode = "201", description = "The company was created; Location points to it")
    @ApiResponse(responseCode = "400", description = "Invalid or missing fields")
    @ApiResponse(responseCode = "409", description = "The company name, the NIF or the operator's email is taken")
    @ApiResponse(responseCode = "502", description = "Keycloak could not create the account")
    public ResponseEntity<CompanyResponse> registerCompany(@Valid @RequestBody CompanyRegistrationRequest request) {
        CompanyResponse created = companyService.registerCompany(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edit a company's name, email and NIF")
    @ApiResponse(responseCode = "200", description = "The company with its new data")
    @ApiResponse(responseCode = "400", description = "Invalid or missing fields")
    @ApiResponse(responseCode = "404", description = "No company with this id")
    @ApiResponse(responseCode = "409", description = "Another company has this name or NIF")
    public CompanyResponse updateCompany(@PathVariable UUID id, @Valid @RequestBody CompanyRequest request) {
        return companyService.updateCompany(id, request);
    }

    @PutMapping("/{id}/status")
    @Operation(summary = "Activate or deactivate a company",
        description = "Deactivating a company also deactivates its operators' accounts, which can no longer log in; "
            + "activating it activates them again.")
    @ApiResponse(responseCode = "200", description = "The company with its new status")
    @ApiResponse(responseCode = "400", description = "Missing status")
    @ApiResponse(responseCode = "404", description = "No company with this id")
    @ApiResponse(responseCode = "502", description = "Keycloak could not change the operators' accounts")
    public CompanyResponse setStatus(@PathVariable UUID id, @Valid @RequestBody CompanyStatusRequest request) {
        return companyService.setActive(id, request.active());
    }
}
