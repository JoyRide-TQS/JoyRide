package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;

import ua.tqs.joyride.service.operator.RulesOfUse;

/** The rules of use of the operator's company (SCRUM-70); the platform's defaults until it saves its own (AC1). */
public record CompanyRulesResponse(
        long minTripMinutes,
        long maxTripMinutes,
        long bookingCutoffMinutes,
        long paymentHoldMinutes,
        BigDecimal minEnergyLevel,
        long turnaroundGapMinutes) {

    public static CompanyRulesResponse from(RulesOfUse rules) {
        return new CompanyRulesResponse(rules.minTripDuration().toMinutes(), rules.maxTripDuration().toMinutes(),
                rules.bookingCutoff().toMinutes(), rules.paymentHold().toMinutes(),
                plain(rules.minEnergyLevel()), rules.turnaroundGap().toMinutes());
    }

    /** 30.00 is sent as 30 and 42.50 as 42.5, never in scientific notation (3E+1). */
    private static BigDecimal plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }
}
