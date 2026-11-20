package ua.tqs.joyride.entity;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Local record of a person who uses JoyRide, linked to their account in the identity provider (Keycloak).
 * Keycloak is the source of truth for credentials and roles; what a user is (admin, operator, tourist)
 * is given by the token and by their profile rows in {@link Admin}, {@code Operator} and {@code Tourist}.
 */
// "user" is a reserved word in PostgreSQL, hence the plural table name.
@Entity
@Table(name = "users")
public class User extends BaseEntity {

    @Column(nullable = false, unique = true)
    private String email;

    /**
     * Id of the user in the identity provider (Keycloak): the {@code sub} claim of their access token.
     * Credentials live only in the identity provider; the backend never stores passwords.
     */
    @Column(name = "external_id", nullable = false, unique = true)
    private String externalId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    private String fname;

    private String lname;

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getExternalId() {
        return externalId;
    }

    public void setExternalId(String externalId) {
        this.externalId = externalId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getFname() {
        return fname;
    }

    public void setFname(String fname) {
        this.fname = fname;
    }

    public String getLname() {
        return lname;
    }

    public void setLname(String lname) {
        this.lname = lname;
    }
}
