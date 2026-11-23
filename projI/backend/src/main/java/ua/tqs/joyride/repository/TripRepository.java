package ua.tqs.joyride.repository;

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

    /** The trips of a company (BR3), soonest first, with their hubs loaded in the same query (SCRUM-54). */
    @EntityGraph(attributePaths = "hub")
    List<Trip> findByCompanyIdOrderByScheduledStartAsc(UUID companyId);

    /** The trips of a vehicle in one state, with their drivers loaded in the same query. */
    @EntityGraph(attributePaths = "driver")
    List<Trip> findByVehicleIdAndStatusStatus(UUID vehicleId, TripState status);
}
