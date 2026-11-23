package ua.tqs.joyride.repository.payment;

import java.util.Collection;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.payment.PaymentAlloc;
import ua.tqs.joyride.entity.payment.PaymentMethodType;

@Repository
public interface PaymentAllocRepository extends JpaRepository<PaymentAlloc, UUID> {

    /** Whether a payment with one of these methods went to the booking (SCRUM-55: online ones are refunded). */
    @Query("""
            select count(a) > 0 from PaymentAlloc a
            where a.booking.id = :bookingId and a.payment.method.method in :methods
            """)
    boolean isPaidWith(@Param("bookingId") UUID bookingId, @Param("methods") Collection<PaymentMethodType> methods);
}
