package ua.tqs.joyride.dto.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The new email (also the login name) and names of an account (SCRUM-48). */
public record AccountProfileRequest(
        @Schema(example = "operator@ria-tours.example", description = "Unique ignoring case")
        @NotBlank @Email @Size(max = 255) String email,

        @Schema(example = "Alex")
        @NotBlank @Size(max = 255) String firstName,

        @Schema(example = "Silva")
        @NotBlank @Size(max = 255) String lastName) {
}
