package ua.tqs.joyride.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.Trip;

/** Trips; the tourists' search (SCRUM-58) is in {@link TripSearchQueries}. */
@Repository
public interface TripRepository extends JpaRepository<Trip, UUID>, TripSearchQueries {
}
