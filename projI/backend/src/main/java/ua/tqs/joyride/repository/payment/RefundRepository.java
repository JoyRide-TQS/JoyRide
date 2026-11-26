package ua.tqs.joyride.repository.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

import ua.tqs.joyride.entity.payment.Refund;

/** Refunds of cancelled bookings (SCRUM-61). */
@Repository
public interface RefundRepository extends JpaRepository<Refund, UUID> {

    /** What was already given back of the payment; zero when nothing was (BR27). */
    @Query("select coalesce(sum(r.amount), 0) from Refund r where r.payment.id = :paymentId")
    BigDecimal refundedOfPayment(@Param("paymentId") UUID paymentId);

    /** The refund, locked until the end of the transaction, so it is sent to the payment provider by one at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Refund r where r.id = :id")
    Optional<Refund> findByIdForUpdate(@Param("id") UUID id);

    /** Refunds not taken by the payment provider yet, recorded before this instant, oldest first. */
    @Query("""
            select r.id from Refund r
            where r.status = ua.tqs.joyride.entity.payment.RefundStatus.PENDING and r.createdAt < :before
            order by r.createdAt
            """)
    List<UUID> findPendingRecordedBefore(@Param("before") Instant before);

    /**
     * Every refund recorded for the tourist's bookings, pending or taken, with the booking's trip and itinerary and the
     * payment's method, for the dashboard's history (SCRUM-68).
     */
    @Query("""
            select r from Refund r
                join fetch r.booking b
                join fetch b.trip
                left join fetch b.itinerary
                join fetch r.payment p
                left join fetch p.method
            where b.tourist.userId = :touristId
            """)
    List<Refund> findAllOfTourist(@Param("touristId") UUID touristId);
}
