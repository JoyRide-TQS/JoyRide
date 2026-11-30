package ua.tqs.joyride.entity.tourist;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import ua.tqs.joyride.entity.BaseEntity;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;

/**
 * An itinerary: trips, possibly from several companies, booked together (SCRUM-60). A tourist builds it as a
 * {@link ItineraryState#DRAFT} for a group of {@link #getSeats() seats} (the same on every trip) and then books it.
 */
@Entity
@Table(name = "itinerary")
public class Itinerary extends BaseEntity {

    private String name;

    /** The user (operator or tourist) who created the itinerary. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    private Company company;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ItineraryState status = ItineraryState.DRAFT;

    /** Seats of the group, booked on every trip of the itinerary. */
    @Column(nullable = false)
    private Integer seats = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** A trip can be in the itineraries of many tourists. Kept in the order they were added. */
    @ManyToMany
    @JoinTable(name = "itinerary_trip",
            joinColumns = @JoinColumn(name = "itinerary_id"),
            inverseJoinColumns = @JoinColumn(name = "trip_id"))
    private List<Trip> trips = new ArrayList<>();

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Company getCompany() {
        return company;
    }

    public void setCompany(Company company) {
        this.company = company;
    }

    public ItineraryState getStatus() {
        return status;
    }

    public void setStatus(ItineraryState status) {
        this.status = status;
    }

    public Integer getSeats() {
        return seats;
    }

    public void setSeats(Integer seats) {
        this.seats = seats;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public List<Trip> getTrips() {
        return trips;
    }

    /** Itineraries saved without a creation time (e.g. test data) get the current time, as the column requires one. */
    @PrePersist
    void defaultCreatedAt() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
