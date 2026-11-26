package ua.tqs.joyride.service.operator;

import java.math.BigDecimal;
import java.time.Duration;

import ua.tqs.joyride.entity.operator.CompanyRules;
import ua.tqs.joyride.entity.tourist.Booking;

/**
 * A company's rules of use (SCRUM-70): how long its trips may last (AC8), how long before departure bookings close
 * (BR12), how long a tourist has to pay (BR15), the minimum energy level of its battery vehicles to be assigned (BR7)
 * and the time a vehicle or driver needs between two trips (BR8).
 */
public record RulesOfUse(
        Duration minTripDuration,
        Duration maxTripDuration,
        Duration bookingCutoff,
        Duration paymentHold,
        BigDecimal minEnergyLevel,
        Duration turnaroundGap) {

    private static final RulesOfUse DEFAULTS = new RulesOfUse(Duration.ofMinutes(30), Duration.ofHours(8),
            Duration.ofMinutes(30), Booking.DEFAULT_HOLD, new BigDecimal("30"), Duration.ofMinutes(15));

    /** AC1: the rules of a company that never saved its own. */
    public static RulesOfUse defaults() {
        return DEFAULTS;
    }

    public static RulesOfUse of(CompanyRules rules) {
        return new RulesOfUse(Duration.ofMinutes(rules.getMinTripMinutes()),
                Duration.ofMinutes(rules.getMaxTripMinutes()), Duration.ofMinutes(rules.getBookingCutoffMinutes()),
                Duration.ofMinutes(rules.getPaymentHoldMinutes()), rules.getMinEnergyLevel(),
                Duration.ofMinutes(rules.getTurnaroundGapMinutes()));
    }
}
