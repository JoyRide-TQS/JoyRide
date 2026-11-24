package ua.tqs.joyride.dto.operator;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.LicenceCategory;

/**
 * A driver of the operator's company, as returned by the API. No account data: drivers do not use the platform.
 */
public record DriverResponse(
        UUID id,
        String firstName,
        String lastName,
        String licenceNumber,
        @Schema(description = "The licence categories the driver holds, in the platform's order")
        List<LicenceCategory> licenceCategories,
        @Schema(type = "string", format = "date", example = "2030-12-31") LocalDate licenceExpiry,
        @Schema(description = "Whether the licence expired before today (Lisbon time), e.g. since registration")
        boolean licenceExpired) {

    public static DriverResponse from(Driver driver, LocalDate today) {
        return new DriverResponse(driver.getId(), driver.getFname(), driver.getLname(), driver.getLicenceNumber(),
                driver.getLicenceCategories().stream().sorted().toList(), driver.getLicenceExpiry(),
                driver.getLicenceExpiry().isBefore(today));
    }
}
