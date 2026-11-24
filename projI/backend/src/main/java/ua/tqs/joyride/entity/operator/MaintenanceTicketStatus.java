package ua.tqs.joyride.entity.operator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import ua.tqs.joyride.entity.BaseEntity;

@Entity
@Table(name = "maintenance_ticket_status")
public class MaintenanceTicketStatus extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true)
    private MaintenanceTicketState status;

    public MaintenanceTicketState getStatus() {
        return status;
    }

    public void setStatus(MaintenanceTicketState status) {
        this.status = status;
    }
}
