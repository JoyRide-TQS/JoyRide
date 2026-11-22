package ua.tqs.joyride.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;

/** Trips; the tourists' search (SCRUM-58) is in {@link TripSearchQueries}. */
@Repository
public interface TripRepository extends JpaRepository<Trip, UUID>, TripSearchQueries {

    /** The trips of a vehicle in one state, with their drivers loaded in the same query. */
    @EntityGraph(attributePaths = "driver")
    List<Trip> findByVehicleIdAndStatusStatus(UUID vehicleId, TripState status);
}
