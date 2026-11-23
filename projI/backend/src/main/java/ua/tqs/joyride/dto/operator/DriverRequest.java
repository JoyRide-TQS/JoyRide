package ua.tqs.joyride.dto.operator;

import java.time.LocalDate;
import java.util.Set;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import ua.tqs.joyride.entity.operator.LicenceCategory;

/**
 * A driver to register in the operator's company (SCRUM-53). The company is never sent: it is the operator's own.
 * Drivers get no account on the platform (AC10): this is only what the company knows about them.
 */
public record DriverRequest(
        @Schema(example = "Ana")
        @NotBlank @Size(max = 255) String firstName,

        @Schema(example = "Sample")
        @NotBlank @Size(max = 255) String lastName,

        @Schema(example = "AV-123456", description = "Registered once per company (BR34); stored trimmed, in upper "
                + "case, so 'av-123456' is the same number")
        @NotBlank @Size(max = 255) String licenceNumber,

        @Schema(example = "[\"B\", \"D\"]", description = "The platform's licence categories the driver holds, "
                + "at least one; the driver drives only vehicles that require one of them (SCRUM-56)")
        @NotEmpty Set<@NotNull LicenceCategory> licenceCategories,

        @Schema(type = "string", format = "date", example = "2030-12-31",
                description = "Must not be in the past (BR34); a licence that expires today is still valid")
        @NotNull LocalDate licenceExpiry) {
}
