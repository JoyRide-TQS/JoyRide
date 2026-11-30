package ua.tqs.joyride.entity.health;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import ua.tqs.joyride.entity.BaseEntity;
import ua.tqs.joyride.service.health.SystemComponent;

/**
 * A time a component of the platform was down (SCRUM-46 AC5): when it went down, why, and when it came back (null
 * while it is still down). A component has at most one open outage (a unique partial index).
 */
@Entity
@Table(name = "component_outage")
public class ComponentOutage extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private SystemComponent component;

    @Column(nullable = false)
    private String reason;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    public SystemComponent getComponent() {
        return component;
    }

    public void setComponent(SystemComponent component) {
        this.component = component;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public void setEndedAt(Instant endedAt) {
        this.endedAt = endedAt;
    }
}
