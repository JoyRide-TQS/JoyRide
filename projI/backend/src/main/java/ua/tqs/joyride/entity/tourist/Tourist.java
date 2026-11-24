package ua.tqs.joyride.entity.tourist;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import ua.tqs.joyride.entity.UserProfile;

/**
 * Tourist profile, referenced by their bookings and payments. The tourist's personal data (email, names,
 * birth date) lives in Keycloak.
 */
@Entity
@Table(name = "tourist")
public class Tourist extends UserProfile {
}
