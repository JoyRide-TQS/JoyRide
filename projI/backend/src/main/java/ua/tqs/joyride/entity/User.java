package ua.tqs.joyride.entity;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Local record of a person who uses JoyRide: only the link to their account in the identity provider (Keycloak),
 * so that bookings, payments and profiles can reference them. Keycloak is the only source of identity data
 * (email, names, birth date) and roles; they are read from the access token and never copied here.
 */
// "user" is a reserved word in PostgreSQL, hence the plural table name.
@Entity
@Table(name = "users")
public class User extends BaseEntity {

    /**
     * Id of the user in the identity provider (Keycloak): the {@code sub} claim of their access token.
     * Credentials live only in the identity provider; the backend never stores passwords.
     */
    @Column(name = "external_id", nullable = false, unique = true)
    private String externalId;

    /** When the person first used JoyRide (their first API call after signing up). */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public String getExternalId() {
        return externalId;
    }

    public void setExternalId(String externalId) {
        this.externalId = externalId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
