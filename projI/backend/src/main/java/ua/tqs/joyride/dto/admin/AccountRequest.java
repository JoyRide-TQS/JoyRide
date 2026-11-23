package ua.tqs.joyride.dto.admin;

import java.util.Set;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import ua.tqs.joyride.security.Role;

/**
 * An account the admin creates in Keycloak, e.g. another operator of a company or another admin (SCRUM-48).
 * Tourists sign up themselves. The temporary password is passed to Keycloak once and never stored or logged.
 */
public record AccountRequest(
        @Schema(example = "operator@ria-tours.example", description = "Unique ignoring case; also the login name")
        @NotBlank @Email @Size(max = 255) String email,

        @Schema(example = "Alex")
        @NotBlank @Size(max = 255) String firstName,

        @Schema(example = "Silva")
        @NotBlank @Size(max = 255) String lastName,

        @Schema(description = "First password; changed at the first login", minLength = 8)
        @NotBlank @Size(min = 8, max = 128) String temporaryPassword,

        @Schema(description = "OPERATOR and/or ADMIN")
        @NotEmpty Set<Role> roles,

        @Schema(description = "The operator's company; required with the OPERATOR role")
        UUID companyId) {

    /** Never shows the password, so it cannot end up in a log. */
    @Override
    public String toString() {
        return "AccountRequest[email=" + email + ", firstName=" + firstName + ", lastName=" + lastName
            + ", temporaryPassword=****, roles=" + roles + ", companyId=" + companyId + "]";
    }
}
