package ua.tqs.joyride.repository.payment;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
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

    /**
     * The company's parts of the payments confirmed in [start, end), with their trip and its vehicle now (the revenue
     * dashboard, SCRUM-72); payments never confirmed have no parts (AC7).
     */
    @Query("""
            select new ua.tqs.joyride.repository.payment.RevenueRow(p.confirmedAt, a.amount, t.id, t.title, t.route,
                t.scheduledStart, v.id, v.code, vt.type)
            from PaymentAlloc a join a.payment p join a.booking b join b.trip t
                left join t.vehicle v left join v.type vt
            where a.company.id = :companyId and p.confirmedAt >= :start and p.confirmedAt < :end
            """)
    List<RevenueRow> findReceivedByCompanyBetween(@Param("companyId") UUID companyId, @Param("start") Instant start,
            @Param("end") Instant end);

    /**
     * The allocations of the tourist's paid bookings that the dashboard lists (SCRUM-68): a payment that went through
     * (SUCCEEDED, or REFUNDED once its bookings were cancelled) of a CONFIRMED or COMPLETED booking, with the booking,
     * its trip (state, company, hub, vehicle and its type), its itinerary and the payment's method.
     */
    @Query("""
            select a from PaymentAlloc a
                join fetch a.payment p
                left join fetch p.method
                join fetch a.booking b
                join fetch b.status s
                left join fetch b.itinerary
                join fetch b.trip t
                left join fetch t.status
                left join fetch t.company
                left join fetch t.hub
                left join fetch t.vehicle v
                left join fetch v.type
            where b.tourist.userId = :touristId
                and p.status in (ua.tqs.joyride.entity.payment.PaymentStatus.SUCCEEDED,
                    ua.tqs.joyride.entity.payment.PaymentStatus.REFUNDED)
                and s.status in (ua.tqs.joyride.entity.tourist.BookingState.CONFIRMED,
                    ua.tqs.joyride.entity.tourist.BookingState.COMPLETED)
            """)
    List<PaymentAlloc> findShownOfTourist(@Param("touristId") UUID touristId);
}
