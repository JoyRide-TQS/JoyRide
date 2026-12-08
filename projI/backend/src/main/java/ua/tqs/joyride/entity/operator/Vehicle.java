package ua.tqs.joyride.entity.operator;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.DynamicUpdate;

import ua.tqs.joyride.entity.BaseEntity;

/**
 * A vehicle of a company's fleet. Only the changed columns are written ({@code @DynamicUpdate}): the telemetry
 * (SCRUM-264) and the operator's changes update different columns of the same vehicle at any time, and neither
 * overwrites the other's.
 */
@Entity
@Table(name = "vehicle")
@DynamicUpdate
public class Vehicle extends BaseEntity {

    private String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "energy_type")
    private EnergyType energyType;

    @Enumerated(EnumType.STRING)
    @Column(name = "licence_category")
    private LicenceCategory licenceCategory;

    @Column(name = "seat_capacity")
    private Integer seatCapacity;

    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hub_id")
    private Hub hub;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "type_id")
    private VehicleType type;

    @Column(precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(precision = 9, scale = 6)
    private BigDecimal longitude;

    @Column(name = "last_telemetry_at")
    private Instant lastTelemetryAt;

    @Column(name = "energy_level", precision = 5, scale = 2)
    private BigDecimal energyLevel;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "status_id")
    private VehicleStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    private Company company;

    /** Whether it is locked, from the telemetry (SCRUM-264); null until it reports. */
    private Boolean locked;

    /** The current fault, from the telemetry (SCRUM-264); null when it has none. Only shown to the operator. */
    @Column(name = "fault_code")
    private String faultCode;

    /** Null when only a reading, not an event, reported the fault. */
    @Enumerated(EnumType.STRING)
    @Column(name = "fault_severity")
    private FaultSeverity faultSeverity;

    @Column(name = "fault_since")
    private Instant faultSince;

    /** Cleared when maintenance finds the vehicle can't be repaired; only then can it be retired from maintenance. */
    @Column(nullable = false)
    private boolean repairable = true;

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public EnergyType getEnergyType() {
        return energyType;
    }

    public void setEnergyType(EnergyType energyType) {
        this.energyType = energyType;
    }

    public LicenceCategory getLicenceCategory() {
        return licenceCategory;
    }

    public void setLicenceCategory(LicenceCategory licenceCategory) {
        this.licenceCategory = licenceCategory;
    }

    public Integer getSeatCapacity() {
        return seatCapacity;
    }

    public void setSeatCapacity(Integer seatCapacity) {
        this.seatCapacity = seatCapacity;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Hub getHub() {
        return hub;
    }

    public void setHub(Hub hub) {
        this.hub = hub;
    }

    public VehicleType getType() {
        return type;
    }

    public void setType(VehicleType type) {
        this.type = type;
    }

    public BigDecimal getLatitude() {
        return latitude;
    }

    public void setLatitude(BigDecimal latitude) {
        this.latitude = latitude;
    }

    public BigDecimal getLongitude() {
        return longitude;
    }

    public void setLongitude(BigDecimal longitude) {
        this.longitude = longitude;
    }

    public Instant getLastTelemetryAt() {
        return lastTelemetryAt;
    }

    public void setLastTelemetryAt(Instant lastTelemetryAt) {
        this.lastTelemetryAt = lastTelemetryAt;
    }

    public BigDecimal getEnergyLevel() {
        return energyLevel;
    }

    public void setEnergyLevel(BigDecimal energyLevel) {
        this.energyLevel = energyLevel;
    }

    public VehicleStatus getStatus() {
        return status;
    }

    public void setStatus(VehicleStatus status) {
        this.status = status;
    }

    public Company getCompany() {
        return company;
    }

    public void setCompany(Company company) {
        this.company = company;
    }

    public boolean isRepairable() {
        return repairable;
    }

    public void setRepairable(boolean repairable) {
        this.repairable = repairable;
    }

    public Boolean getLocked() {
        return locked;
    }

    public void setLocked(Boolean locked) {
        this.locked = locked;
    }

    public String getFaultCode() {
        return faultCode;
    }

    public FaultSeverity getFaultSeverity() {
        return faultSeverity;
    }

    public Instant getFaultSince() {
        return faultSince;
    }

    /** Sets the current fault; a null code clears it, with its severity and start. */
    public void setFault(String code, FaultSeverity severity, Instant since) {
        this.faultCode = code;
        this.faultSeverity = code == null ? null : severity;
        this.faultSince = code == null ? null : since;
    }
}
