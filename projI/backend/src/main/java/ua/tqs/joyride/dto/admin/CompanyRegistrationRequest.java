package ua.tqs.joyride.dto.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A company to register with the account of its first operator (SCRUM-48). */
public record CompanyRegistrationRequest(
        @Schema(example = "Ria Tours", description = "Unique ignoring case")
        @NotBlank @Size(max = 255) String name,

        @Schema(example = "contact@ria-tours.example")
        @NotBlank @Email @Size(max = 255) String email,

        @Schema(example = "999999990", description = "Portuguese tax number: 9 digits, unique")
        @NotBlank @Pattern(regexp = CompanyRequest.NIF_PATTERN, message = "must have 9 digits") String nif,

        @Schema(description = "The company's first operator, created in Keycloak with the OPERATOR role")
        @NotNull @Valid OperatorAccountRequest operator) {
}
