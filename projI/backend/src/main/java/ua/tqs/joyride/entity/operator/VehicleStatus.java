package ua.tqs.joyride.entity.operator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import ua.tqs.joyride.entity.BaseEntity;

@Entity
@Table(name = "vehicle_status")
public class VehicleStatus extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true)
    private VehicleState status;

    public VehicleState getStatus() {
        return status;
    }

    public void setStatus(VehicleState status) {
        this.status = status;
    }
}
