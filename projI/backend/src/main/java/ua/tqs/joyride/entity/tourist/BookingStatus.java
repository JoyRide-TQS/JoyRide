package ua.tqs.joyride.entity.tourist;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import ua.tqs.joyride.entity.BaseEntity;

@Entity
@Table(name = "booking_status")
public class BookingStatus extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true)
    private BookingState status;

    public BookingState getStatus() {
        return status;
    }

    public void setStatus(BookingState status) {
        this.status = status;
    }
}
