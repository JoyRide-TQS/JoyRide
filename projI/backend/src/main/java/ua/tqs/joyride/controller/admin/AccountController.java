package ua.tqs.joyride.controller.admin;

import java.net.URI;

import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import ua.tqs.joyride.config.OpenApiConfig;
import ua.tqs.joyride.dto.admin.AccountPageResponse;
import ua.tqs.joyride.dto.admin.AccountProfileRequest;
import ua.tqs.joyride.dto.admin.AccountRequest;
import ua.tqs.joyride.dto.admin.AccountResponse;
import ua.tqs.joyride.dto.admin.AccountRolesRequest;
import ua.tqs.joyride.dto.admin.AccountStatusRequest;
import ua.tqs.joyride.service.admin.AccountAdminService;

/**
 * Every account of the platform (tourists, operators and admins), managed by admins (SCRUM-48). Accounts live in
 * Keycloak; {@code id} is the account's id there.
 */
@RestController
@RequestMapping("/api/v1/accounts")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = OpenApiConfig.BEARER_SCHEME)
@Tag(name = "Accounts (admin)", description = "List, create and edit accounts, their roles and status")
@ApiResponse(responseCode = "401", description = "Nobody is logged in",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "Not an admin",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "502", description = "Keycloak could not be reached",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class AccountController {

    private final AccountAdminService accountService;

    public AccountController(AccountAdminService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    @Operation(summary = "List the accounts, a page at a time")
    @ApiResponse(responseCode = "200", description = "One page of accounts")
    @ApiResponse(responseCode = "400", description = "Invalid page, size or search")
    public AccountPageResponse listAccounts(
            @Parameter(description = "Text to look for in the email or names")
            @RequestParam(required = false) @Size(max = 255) String search,
            @Parameter(description = "Page number, from 0")
            @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
            @Parameter(description = "Accounts per page")
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return accountService.listAccounts(search, page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get an account")
    @ApiResponse(responseCode = "200", description = "The account")
    @ApiResponse(responseCode = "404", description = "No account with this id")
    public AccountResponse getAccount(@PathVariable String id) {
        return accountService.getAccount(id);
    }

    @PostMapping
    @Operation(summary = "Create an operator or admin account",
        description = "Created in Keycloak with a temporary password, which the person must change at their first "
            + "login. Tourists sign up themselves.")
    @ApiResponse(responseCode = "201", description = "The account was created; Location points to it")
    @ApiResponse(responseCode = "400", description = "Invalid or missing fields")
    @ApiResponse(responseCode = "404", description = "No company with this id")
    @ApiResponse(responseCode = "409", description = "An account already has this email")
    @ApiResponse(responseCode = "422", description = "TOURIST asked, or an operator without an active company")
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody AccountRequest request) {
        AccountResponse created = accountService.createAccount(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edit an account's email and names")
    @ApiResponse(responseCode = "200", description = "The account with its new data")
    @ApiResponse(responseCode = "400", description = "Invalid or missing fields")
    @ApiResponse(responseCode = "404", description = "No account with this id")
    @ApiResponse(responseCode = "409", description = "Another account has this email")
    public AccountResponse updateAccount(@PathVariable String id, @Valid @RequestBody AccountProfileRequest request) {
        return accountService.updateProfile(id, request);
    }

    @PutMapping("/{id}/roles")
    @Operation(summary = "Set an account's roles",
        description = "OPERATOR needs an active company. TOURIST needs a birth date showing the person is 18 or "
            + "older (BR1). Admins cannot take away their own ADMIN role.")
    @ApiResponse(responseCode = "200", description = "The account with its new roles")
    @ApiResponse(responseCode = "400", description = "No roles, or an unknown role")
    @ApiResponse(responseCode = "404", description = "No account or company with this id")
    @ApiResponse(responseCode = "422", description = "A rule above is broken")
    public AccountResponse setRoles(@PathVariable String id, @Valid @RequestBody AccountRolesRequest request) {
        return accountService.setRoles(id, request);
    }

    @PutMapping("/{id}/status")
    @Operation(summary = "Activate or deactivate an account",
        description = "A deactivated account cannot log in and its sessions end. Admins cannot deactivate "
            + "themselves; an operator of a deactivated company is activated with the company.")
    @ApiResponse(responseCode = "200", description = "The account with its new status")
    @ApiResponse(responseCode = "400", description = "Missing status")
    @ApiResponse(responseCode = "404", description = "No account with this id")
    @ApiResponse(responseCode = "422", description = "A rule above is broken")
    public AccountResponse setStatus(@PathVariable String id, @Valid @RequestBody AccountStatusRequest request) {
        return accountService.setEnabled(id, request.enabled());
    }
}
