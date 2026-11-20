package ua.tqs.joyride.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

@Entity
@Table(name = "trip_status")
public class TripStatus extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true)
    private TripState status;

    public TripState getStatus() {
        return status;
    }

    public void setStatus(TripState status) {
        this.status = status;
    }
}
