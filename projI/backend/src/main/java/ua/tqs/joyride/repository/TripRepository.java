package ua.tqs.joyride.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.repository.tripsearch.TripSearchQueries;

/** Trips; the tourists' search (SCRUM-58) is in the fragment {@link TripSearchQueries} (package tripsearch). */
@Repository
public interface TripRepository extends JpaRepository<Trip, UUID>, TripSearchQueries {

    /**
     * The trip, locked until the end of the transaction ({@code SELECT ... FOR UPDATE}): bookings of the same trip
     * then count its seats one after the other, so two tourists can never both get the last seat (BR11).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id")
    Optional<Trip> findByIdForUpdate(@Param("id") UUID id);

    /**
     * The other trips that would clash with a trip moved to [start, end): scheduled or running, and overlapping it;
     * back to back is not an overlap (SCRUM-55 AC5).
     */
    String CLASHES = """
            t.id <> :tripId
                and t.status.status in (ua.tqs.joyride.entity.TripState.SCHEDULED,
                    ua.tqs.joyride.entity.TripState.IN_PROGRESS)
                and t.scheduledStart < :end and t.scheduledEnd > :start
            """;

    /** The other trips of a vehicle that overlap [start, end) (SCRUM-55 AC5). */
    @Query("select t from Trip t where t.vehicle.id = :vehicleId and " + CLASHES)
    List<Trip> findClashesOfVehicle(@Param("vehicleId") UUID vehicleId, @Param("tripId") UUID tripId,
            @Param("start") Instant start, @Param("end") Instant end);

    /** The other trips of a driver that overlap [start, end) (SCRUM-55 AC5). */
    @Query("select t from Trip t where t.driver.id = :driverId and " + CLASHES)
    List<Trip> findClashesOfDriver(@Param("driverId") UUID driverId, @Param("tripId") UUID tripId,
            @Param("start") Instant start, @Param("end") Instant end);

    /**
     * The trips of a company (BR3), soonest first, with their hubs (SCRUM-54), vehicles and drivers (SCRUM-56) loaded
     * in the same query.
     */
    @EntityGraph(attributePaths = {"hub", "vehicle", "driver"})
    List<Trip> findByCompanyIdOrderByScheduledStartAsc(UUID companyId);

    /** The trips of a vehicle in one state, with their drivers loaded in the same query. */
    @EntityGraph(attributePaths = "driver")
    List<Trip> findByVehicleIdAndStatusStatus(UUID vehicleId, TripState status);

    /**
     * The trips of a vehicle in one state, by id, locked until the end of the transaction ({@code SELECT ... FOR
     * UPDATE}). A vehicle taken out of service locks its trips before itself, in the order of a trip assignment (trip,
     * then vehicle), so the two never deadlock. The state is matched in a subquery so that only trip rows are locked,
     * never the shared trip_status row.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.vehicle.id = :vehicleId "
            + "and t.status.id in (select s.id from TripStatus s where s.status = :status) order by t.id")
    List<Trip> findByVehicleIdAndStatusForUpdate(@Param("vehicleId") UUID vehicleId,
            @Param("status") TripState status);

    /** Whether the vehicle has a trip in this state besides this one: a released vehicle stays RESERVED if so. */
    boolean existsByVehicleIdAndStatusStatusAndIdNot(UUID vehicleId, TripState status, UUID tripId);

    /** Whether the driver has a trip in this state besides this one, e.g. another trip in progress (SCRUM-57). */
    boolean existsByDriverIdAndStatusStatusAndIdNot(UUID driverId, TripState status, UUID tripId);

    /**
     * The company's trips scheduled to start in [from, to), in every state, by scheduled start, with what the
     * operator's dashboard shows loaded in the same query; only the hub's when hubId is not null (SCRUM-69).
     */
    @EntityGraph(attributePaths = {"status", "hub", "vehicle", "driver"})
    @Query("""
            select t from Trip t where t.company.id = :companyId and (:hubId is null or t.hub.id = :hubId)
                and t.scheduledStart >= :from and t.scheduledStart < :to
            order by t.scheduledStart, t.id
            """)
    List<Trip> findOfCompanyStartingBetween(@Param("companyId") UUID companyId, @Param("hubId") UUID hubId,
            @Param("from") Instant from, @Param("to") Instant to);

    /** As {@link #findOfCompanyStartingBetween}, for the SCHEDULED trips that start at or after from (SCRUM-69). */
    @EntityGraph(attributePaths = {"status", "hub", "vehicle", "driver"})
    @Query("""
            select t from Trip t where t.company.id = :companyId and (:hubId is null or t.hub.id = :hubId)
                and t.status.status = ua.tqs.joyride.entity.TripState.SCHEDULED and t.scheduledStart >= :from
            order by t.scheduledStart, t.id
            """)
    List<Trip> findScheduledOfCompanyFrom(@Param("companyId") UUID companyId, @Param("hubId") UUID hubId,
            @Param("from") Instant from);

    /** The hub's trips in this state, soonest first, e.g. those its new opening hours may leave out (SCRUM-70). */
    List<Trip> findByHubIdAndStatusStatusOrderByScheduledStartAsc(UUID hubId, TripState status);
}
