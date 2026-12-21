package ua.tqs.joyride.repository.tourist;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

import ua.tqs.joyride.entity.tourist.Booking;
import ua.tqs.joyride.entity.tourist.BookingState;

/**
 * Bookings. A booking holds its seats while it is paid ({@code CONFIRMED}) or unpaid ({@code PENDING_PAYMENT}) and
 * {@code now} is not past its own deadline to pay ({@code expiresAt}, its company's hold time from when it was made,
 * BR15, SCRUM-70), even before the scheduled job marks it {@code EXPIRED}.
 */
@Repository
public interface BookingRepository extends JpaRepository<Booking, UUID> {

    String HOLDS_SEATS = """
            (b.status.status = ua.tqs.joyride.entity.tourist.BookingState.CONFIRMED
                or (b.status.status = ua.tqs.joyride.entity.tourist.BookingState.PENDING_PAYMENT
                    and b.expiresAt >= :now))
            """;

    /** Seats held on the trip by every tourist (BR11). */
    @Query("select cast(coalesce(sum(b.seats), 0) as Integer) from Booking b where b.trip.id = :tripId and "
            + HOLDS_SEATS)
    int seatsHeldOnTrip(@Param("tripId") UUID tripId, @Param("now") Instant now);

    /** Seats held on the trip by this tourist (BR33). */
    @Query("select cast(coalesce(sum(b.seats), 0) as Integer) from Booking b where b.trip.id = :tripId "
            + "and b.tourist.userId = :touristId and " + HOLDS_SEATS)
    int seatsHeldOnTripByTourist(@Param("tripId") UUID tripId, @Param("touristId") UUID touristId,
            @Param("now") Instant now);

    /** Whether the tourist has an unpaid booking on the trip that is still within its time to pay. */
    @Query("""
            select count(b) > 0 from Booking b
            where b.trip.id = :tripId and b.tourist.userId = :touristId
                and b.status.status = ua.tqs.joyride.entity.tourist.BookingState.PENDING_PAYMENT
                and b.expiresAt >= :now
            """)
    boolean existsUnpaid(@Param("tripId") UUID tripId, @Param("touristId") UUID touristId,
            @Param("now") Instant now);

    /** The tourist's own booking; another tourist's booking is not found, so its existence is not revealed. */
    Optional<Booking> findByIdAndTouristUserId(UUID id, UUID touristUserId);

    /**
     * Every booking of the tourist, newest first, with its trip, company, departure hub and vehicle type, for the
     * lists of the web UI (e.g. the cart, SCRUM-62).
     */
    @Query("""
            select b from Booking b
                join fetch b.status
                join fetch b.trip t
                left join fetch t.company
                left join fetch t.hub
                left join fetch t.vehicle v
                left join fetch v.type
            where b.tourist.userId = :touristId
            order by b.createdAt desc, b.id
            """)
    List<Booking> findAllOfTourist(@Param("touristId") UUID touristId);

    /** The tourist's own bookings among these ids; another tourist's are left out (SCRUM-62). */
    List<Booking> findByIdInAndTouristUserId(Collection<UUID> ids, UUID touristUserId);

    /** The bookings made by booking the tourist's itinerary (BR14), paid together (BR25). */
    List<Booking> findByItineraryIdAndTouristUserId(UUID itineraryId, UUID touristUserId);

    /**
     * The tourist's own booking, locked until the end of the transaction, so two cancellations of it (or a
     * cancellation and Stripe's report of its payment) happen one after the other: it is refunded once (SCRUM-61).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id and b.tourist.userId = :touristId")
    Optional<Booking> lockByIdAndTourist(@Param("id") UUID id, @Param("touristId") UUID touristId);

    /**
     * The itinerary the tourist's booking was booked with; empty for a single trip (or a booking that is not theirs).
     * Read without loading the booking, so the bookings can then be locked and read afresh.
     */
    @Query("select b.itinerary.id from Booking b where b.id = :id and b.tourist.userId = :touristId")
    Optional<UUID> itineraryOf(@Param("id") UUID id, @Param("touristId") UUID touristId);

    /**
     * The bookings of a trip in these states, locked like {@link #lockByIdAndTourist} and in id order: an operator
     * cancelling the trip and its tourists cancelling their bookings happen one after the other (SCRUM-55, SCRUM-61),
     * and so do an operator starting the trip and Stripe's report of a payment of its bookings (SCRUM-446).
     * The state is checked in a subquery, so only the bookings are locked.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from Booking b
            where b.trip.id = :tripId
                and b.status.id in (select s.id from BookingStatus s where s.status in :states)
            order by b.id
            """)
    List<Booking> lockByTripIdAndStatusIn(@Param("tripId") UUID tripId,
            @Param("states") Collection<BookingState> states);

    /** The bookings of the tourist's itinerary, locked like {@link #lockByIdAndTourist}, in id order (no deadlock). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from Booking b
            where b.itinerary.id = :itineraryId and b.tourist.userId = :touristId
            order by b.id
            """)
    List<Booking> lockAllOfItinerary(@Param("itineraryId") UUID itineraryId, @Param("touristId") UUID touristId);

    /**
     * The bookings a payment pays, locked like {@link #lockByIdAndTourist} and in the same (id) order, and read
     * afresh: when Stripe reports the payment, a booking cancelled meanwhile is seen as CANCELLED (SCRUM-61).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from Payment p join p.bookings b
            where p.id = :paymentId
            order by b.id
            """)
    List<Booking> lockAllOfPayment(@Param("paymentId") UUID paymentId);
    /** The bookings of a trip in these states, e.g. those a change or a cancellation of the trip concerns (SCRUM-55). */
    List<Booking> findByTripIdAndStatusStatusIn(UUID tripId, Collection<BookingState> states);

    /** BR15: marks EXPIRED every unpaid booking whose deadline to pay is before now. Returns how many expired. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update booking set status_id = (select id from booking_status where status = 'EXPIRED')
            where status_id = (select id from booking_status where status = 'PENDING_PAYMENT')
                and expires_at < :now
            """)
    int expireUnpaidPastDeadline(@Param("now") Instant now);

    /**
     * The seats booked on each of these trips: paid (CONFIRMED, or COMPLETED once the trip ended) or unpaid and still
     * within their time to pay (BR15). Trips with none are left out (the operator's dashboard, SCRUM-69).
     */
    @Query("""
            select new ua.tqs.joyride.repository.tourist.TripBookedSeats(b.trip.id, sum(b.seats)) from Booking b
            where b.trip.id in :tripIds
                and (b.status.status in (ua.tqs.joyride.entity.tourist.BookingState.CONFIRMED,
                        ua.tqs.joyride.entity.tourist.BookingState.COMPLETED)
                    or (b.status.status = ua.tqs.joyride.entity.tourist.BookingState.PENDING_PAYMENT
                        and b.expiresAt >= :now))
            group by b.trip.id
            """)
    List<TripBookedSeats> bookedSeatsOnTrips(@Param("tripIds") Collection<UUID> tripIds, @Param("now") Instant now);
}
