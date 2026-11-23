package ua.tqs.joyride.dto.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The account of a company's operator, created in Keycloak (SCRUM-48). The temporary password is passed to Keycloak
 * once and never stored or logged; the operator must change it at their first login.
 */
public record OperatorAccountRequest(
        @Schema(example = "operator@ria-tours.example", description = "Unique ignoring case; also the login name")
        @NotBlank @Email @Size(max = 255) String email,

        @Schema(example = "Alex")
        @NotBlank @Size(max = 255) String firstName,

        @Schema(example = "Silva")
        @NotBlank @Size(max = 255) String lastName,

        @Schema(description = "First password; changed by the operator at their first login", minLength = 8)
        @NotBlank @Size(min = 8, max = 128) String temporaryPassword) {

    /** Never shows the password, so it cannot end up in a log. */
    @Override
    public String toString() {
        return "OperatorAccountRequest[email=" + email + ", firstName=" + firstName + ", lastName=" + lastName
            + ", temporaryPassword=****]";
    }
}
