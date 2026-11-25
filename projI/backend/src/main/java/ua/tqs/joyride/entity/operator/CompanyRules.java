package ua.tqs.joyride.entity.operator;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * The rules of use a company saved (SCRUM-70); a company without them has the platform's defaults
 * ({@code RulesOfUse.defaults()}). Times are in whole minutes, the energy level a percentage.
 */
@Entity
@Table(name = "company_rules")
public class CompanyRules {

    @Id
    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "min_trip_minutes", nullable = false)
    private int minTripMinutes;

    @Column(name = "max_trip_minutes", nullable = false)
    private int maxTripMinutes;

    @Column(name = "booking_cutoff_minutes", nullable = false)
    private int bookingCutoffMinutes;

    @Column(name = "payment_hold_minutes", nullable = false)
    private int paymentHoldMinutes;

    @Column(name = "min_energy_level", precision = 5, scale = 2, nullable = false)
    private BigDecimal minEnergyLevel;

    @Column(name = "turnaround_gap_minutes", nullable = false)
    private int turnaroundGapMinutes;

    protected CompanyRules() {
    }

    public CompanyRules(UUID companyId) {
        this.companyId = companyId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public int getMinTripMinutes() {
        return minTripMinutes;
    }

    public void setMinTripMinutes(int minTripMinutes) {
        this.minTripMinutes = minTripMinutes;
    }

    public int getMaxTripMinutes() {
        return maxTripMinutes;
    }

    public void setMaxTripMinutes(int maxTripMinutes) {
        this.maxTripMinutes = maxTripMinutes;
    }

    public int getBookingCutoffMinutes() {
        return bookingCutoffMinutes;
    }

    public void setBookingCutoffMinutes(int bookingCutoffMinutes) {
        this.bookingCutoffMinutes = bookingCutoffMinutes;
    }

    public int getPaymentHoldMinutes() {
        return paymentHoldMinutes;
    }

    public void setPaymentHoldMinutes(int paymentHoldMinutes) {
        this.paymentHoldMinutes = paymentHoldMinutes;
    }

    public BigDecimal getMinEnergyLevel() {
        return minEnergyLevel;
    }

    public void setMinEnergyLevel(BigDecimal minEnergyLevel) {
        this.minEnergyLevel = minEnergyLevel;
    }

    public int getTurnaroundGapMinutes() {
        return turnaroundGapMinutes;
    }

    public void setTurnaroundGapMinutes(int turnaroundGapMinutes) {
        this.turnaroundGapMinutes = turnaroundGapMinutes;
    }
}
