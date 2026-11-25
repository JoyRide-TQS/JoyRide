package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnore;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * The rules of use an operator saves for their company (SCRUM-70): all of them at once. Times are in whole minutes.
 */
public record CompanyRulesRequest(
        @Schema(example = "30", description = "Shortest trip allowed (AC8)")
        @NotNull @Min(1) Integer minTripMinutes,

        @Schema(example = "480", description = "Longest trip allowed (AC8); at least minTripMinutes")
        @NotNull @Min(1) Integer maxTripMinutes,

        @Schema(example = "30", description = "Bookings close this long before departure (BR12)")
        @NotNull @Min(0) Integer bookingCutoffMinutes,

        @Schema(example = "15", description = "Time a tourist has to pay a booking before it expires (BR15)")
        @NotNull @Min(1) Integer paymentHoldMinutes,

        @Schema(example = "30", description = "Minimum energy level, in %, of a battery vehicle to be assigned (BR7)")
        @NotNull @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal minEnergyLevel,

        @Schema(example = "15", description = "Time a vehicle or driver needs between two trips (BR8)")
        @NotNull @Min(0) Integer turnaroundGapMinutes) {

    /** AC7: the minimum duration is not above the maximum (reported as errors.minTripMinutesAtMostMax). */
    @JsonIgnore
    @Schema(hidden = true)
    @AssertTrue(message = "the minimum trip duration cannot be greater than the maximum")
    public boolean isMinTripMinutesAtMostMax() {
        return minTripMinutes == null || maxTripMinutes == null || minTripMinutes <= maxTripMinutes;
    }
}
