package ua.tqs.joyride.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.Trip;

/** Trips; the tourists' search (SCRUM-58) is in {@link TripSearchQueries}. */
@Repository
public interface TripRepository extends JpaRepository<Trip, UUID>, TripSearchQueries {

    /**
     * Name and address of the hubs that trips which can still be booked leave from (scheduled, not started, starting
     * at {@code notBefore} or later), without repetitions, by name.
     */
    @Query("""
            select distinct new ua.tqs.joyride.repository.DeparturePointRow(h.name, h.address)
            from Trip t
            join t.hub h
            where t.status.status = ua.tqs.joyride.entity.TripState.SCHEDULED
              and t.actualStart is null
              and t.scheduledStart >= :notBefore
            order by h.name, h.address
            """)
    List<DeparturePointRow> findDeparturePointsOfAvailableTrips(@Param("notBefore") Instant notBefore);

    /** The companies that run trips which can still be booked (as above), without repetitions, by name. */
    @Query("""
            select distinct new ua.tqs.joyride.repository.CompanyRow(c.id, c.name)
            from Trip t
            join t.company c
            where t.status.status = ua.tqs.joyride.entity.TripState.SCHEDULED
              and t.actualStart is null
              and t.scheduledStart >= :notBefore
            order by c.name, c.id
            """)
    List<CompanyRow> findCompaniesOfAvailableTrips(@Param("notBefore") Instant notBefore);
}
