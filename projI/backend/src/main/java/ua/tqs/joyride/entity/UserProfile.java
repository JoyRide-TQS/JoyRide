package ua.tqs.joyride.entity;

import java.util.UUID;

import org.hibernate.Hibernate;

import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.OneToOne;

/**
 * Common base for role-specific user profiles (Admin, Operator, Tourist).
 * The profile shares its primary key with the owning {@link User} through the {@code user_id} column.
 */
@MappedSuperclass
public abstract class UserProfile {

    @Id
    private UUID userId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    public UUID getUserId() {
        return userId;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof UserProfile other) || Hibernate.getClass(this) != Hibernate.getClass(other)) {
            return false;
        }
        // Use the getter, not the field: on a lazy Hibernate proxy the field is always null.
        return getUserId() != null && getUserId().equals(other.getUserId());
    }

    @Override
    public final int hashCode() {
        return Hibernate.getClass(this).hashCode();
    }
}
