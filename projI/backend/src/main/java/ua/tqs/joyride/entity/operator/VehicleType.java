package ua.tqs.joyride.entity.operator;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import ua.tqs.joyride.entity.BaseEntity;

/**
 * The "Type" of the domain model: the kind of vehicle.
 * Named VehicleType to avoid confusion with {@code java.lang.reflect.Type}.
 */
@Entity
@Table(name = "type")
public class VehicleType extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true)
    private VehicleCategory type;

    public VehicleCategory getType() {
        return type;
    }

    public void setType(VehicleCategory type) {
        this.type = type;
    }
}
