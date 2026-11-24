package ua.tqs.joyride.entity.operator;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import ua.tqs.joyride.entity.BaseEntity;

@Entity
@Table(name = "maintenance_ticket")
public class MaintenanceTicket extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vehicle_id")
    private Vehicle vehicle;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    private Company company;

    private String title;

    private String description;

    @Enumerated(EnumType.STRING)
    private MaintenancePriority priority;

    @Column(name = "opened_at")
    private Instant openedAt;

    @Column(name = "sla_deadline")
    private Instant slaDeadline;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "sla_met")
    private Boolean slaMet;

    @Enumerated(EnumType.STRING)
    private MaintenanceOutcome outcome;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "status_id")
    private MaintenanceTicketStatus status;

    public Vehicle getVehicle() {
        return vehicle;
    }

    public void setVehicle(Vehicle vehicle) {
        this.vehicle = vehicle;
    }

    public Company getCompany() {
        return company;
    }

    public void setCompany(Company company) {
        this.company = company;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public MaintenanceTicketStatus getStatus() {
        return status;
    }

    public void setStatus(MaintenanceTicketStatus status) {
        this.status = status;
    }

    public MaintenancePriority getPriority() {
        return priority;
    }

    public void setPriority(MaintenancePriority priority) {
        this.priority = priority;
    }

    public Instant getOpenedAt() {
        return openedAt;
    }

    public void setOpenedAt(Instant openedAt) {
        this.openedAt = openedAt;
    }

    public Instant getSlaDeadline() {
        return slaDeadline;
    }

    public void setSlaDeadline(Instant slaDeadline) {
        this.slaDeadline = slaDeadline;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(Instant closedAt) {
        this.closedAt = closedAt;
    }

    /** Whether the ticket was closed by its SLA deadline (BR30); null until it is closed. */
    public Boolean getSlaMet() {
        return slaMet;
    }

    public void setSlaMet(Boolean slaMet) {
        this.slaMet = slaMet;
    }

    public MaintenanceOutcome getOutcome() {
        return outcome;
    }

    public void setOutcome(MaintenanceOutcome outcome) {
        this.outcome = outcome;
    }
}
