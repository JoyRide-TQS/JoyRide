package ua.tqs.joyride.entity.tourist;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import ua.tqs.joyride.entity.BaseEntity;
import ua.tqs.joyride.entity.Itinerary;
import ua.tqs.joyride.entity.Trip;

@Entity
@Table(name = "booking")
public class Booking extends BaseEntity {

    /** BR15: the platform's default time to pay, the hold of a company that keeps the default rules (SCRUM-70). */
    public static final Duration DEFAULT_HOLD = Duration.ofMinutes(15);

    private Integer seats;

    @Column(precision = 10, scale = 2)
    private BigDecimal price;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "status_id")
    private BookingStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tourist_id")
    private Tourist tourist;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trip_id")
    private Trip trip;

    private String code;

    /** The itinerary this booking was made with (SCRUM-60); null for a booking of a single trip. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "itinerary_id")
    private Itinerary itinerary;

    /**
     * When the booking was made. Set by the service from the platform clock, so the rules can be tested at their exact
     * boundary.
     */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * Until when an unpaid booking holds its seats and can be paid (BR15): its creation time plus its company's
     * payment hold time when it was made (SCRUM-70), so a later change of the rules does not move it.
     */
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "checked_in_at")
    private Instant checkedInAt;

    /**
     * When the booking's trip was rescheduled (SCRUM-55 AC4): the tourist may then cancel it with a full refund,
     * whatever the usual cancellation rules. Null while the trip keeps its schedule.
     */
    @Column(name = "rescheduled_at")
    private Instant rescheduledAt;

    public Integer getSeats() {
        return seats;
    }

    public void setSeats(Integer seats) {
        this.seats = seats;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public void setPrice(BigDecimal price) {
        this.price = price;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public void setStatus(BookingStatus status) {
        this.status = status;
    }

    public Tourist getTourist() {
        return tourist;
    }

    public void setTourist(Tourist tourist) {
        this.tourist = tourist;
    }

    public Trip getTrip() {
        return trip;
    }

    public void setTrip(Trip trip) {
        this.trip = trip;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public Itinerary getItinerary() {
        return itinerary;
    }

    public void setItinerary(Itinerary itinerary) {
        this.itinerary = itinerary;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * The end of the time to pay (BR15). A booking that was never given one (e.g. test data) has the platform's
     * default hold from its creation.
     */
    public Instant getExpiresAt() {
        if (expiresAt == null && createdAt != null) {
            return createdAt.plus(DEFAULT_HOLD);
        }
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    /**
     * Bookings saved without a creation time or a deadline (e.g. test data) get the current time and the platform's
     * default hold, as the columns require them.
     */
    @PrePersist
    void defaultTimes() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (expiresAt == null) {
            expiresAt = createdAt.plus(DEFAULT_HOLD);
        }
    }

    public Instant getRescheduledAt() {
        return rescheduledAt;
    }

    public void setRescheduledAt(Instant rescheduledAt) {
        this.rescheduledAt = rescheduledAt;
    }

    public Instant getCheckedInAt() {
        return checkedInAt;
    }

    public void setCheckedInAt(Instant checkedInAt) {
        this.checkedInAt = checkedInAt;
    }
}
