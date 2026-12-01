package ua.tqs.joyride.entity.payment;

import java.math.BigDecimal;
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
import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.Tourist;

/**
 * A payment by a tourist. An online payment (SCRUM-62) pays one booking, or every booking of an itinerary in one
 * step (BR25); Stripe knows it by {@link #getExternalId() its PaymentIntent}. How its amount is split between
 * companies is recorded in {@link PaymentAlloc}s once it succeeds.
 */
@Entity
@Table(name = "payment")
public class Payment extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "method_id")
    private PaymentMethod method;

    @Column(precision = 10, scale = 2)
    private BigDecimal amount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tourist_id")
    private Tourist tourist;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status = PaymentStatus.PENDING;

    /** The payment gateway's id for it (Stripe's PaymentIntent id); unique. */
    @Column(name = "external_id", unique = true)
    private String externalId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** When Stripe confirmed it and its bookings (SCRUM-72: the day it counts as revenue); null until then. */
    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    /** The bookings this payment pays. */
    @ManyToMany
    @JoinTable(name = "payment_booking",
            joinColumns = @JoinColumn(name = "payment_id"),
            inverseJoinColumns = @JoinColumn(name = "booking_id"))
    private List<Booking> bookings = new ArrayList<>();

    public PaymentMethod getMethod() {
        return method;
    }

    public void setMethod(PaymentMethod method) {
        this.method = method;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public Tourist getTourist() {
        return tourist;
    }

    public void setTourist(Tourist tourist) {
        this.tourist = tourist;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public void setStatus(PaymentStatus status) {
        this.status = status;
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

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public void setConfirmedAt(Instant confirmedAt) {
        this.confirmedAt = confirmedAt;
    }

    public List<Booking> getBookings() {
        return bookings;
    }

    /** Payments saved without a creation time (e.g. test data) get the current time, as the column requires one. */
    @PrePersist
    void defaultCreatedAt() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
