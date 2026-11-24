package ua.tqs.joyride.repository.payment;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

import ua.tqs.joyride.entity.payment.Payment;
import ua.tqs.joyride.entity.payment.PaymentMethodType;
import ua.tqs.joyride.entity.payment.PaymentStatus;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    /**
     * The payment, locked until the end of the transaction, so two webhooks about it (e.g. Stripe sending the same
     * one twice at once) are handled one after the other and confirm its bookings only once (BR24).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    Optional<Payment> findByIdForUpdate(@Param("id") UUID id);

    /** The tourist's own payment; another tourist's is not found, so its existence is not revealed. */
    Optional<Payment> findByIdAndTouristUserId(UUID id, UUID touristUserId);

    /** A payment of the booking in this state, e.g. one already started and still waiting for Stripe. */
    Optional<Payment> findFirstByBookingsIdAndStatus(UUID bookingId, PaymentStatus status);

    /**
     * The payment with one of these methods that paid the booking (the one allocated to it, BR25), locked until the
     * end of the transaction, so what is refunded of it is added up one cancellation at a time and never exceeds it
     * (BR27, SCRUM-61). The conditions are in a subquery, so only the payment row is locked.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select p from Payment p
            where p.id in (
                select a.payment.id from PaymentAlloc a
                where a.booking.id = :bookingId and a.payment.method.method in :methods)
            """)
    Optional<Payment> lockPaymentOfBooking(@Param("bookingId") UUID bookingId,
            @Param("methods") Collection<PaymentMethodType> methods);
}
