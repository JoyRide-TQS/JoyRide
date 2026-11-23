package ua.tqs.joyride.repository.payment;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.payment.Refund;

/** Refunds of cancelled bookings (SCRUM-61). */
@Repository
public interface RefundRepository extends JpaRepository<Refund, UUID> {

    /** What was already given back of the payment; zero when nothing was (BR27). */
    @Query("select coalesce(sum(r.amount), 0) from Refund r where r.payment.id = :paymentId")
    BigDecimal refundedOfPayment(@Param("paymentId") UUID paymentId);
}
