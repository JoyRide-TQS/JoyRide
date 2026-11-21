package ua.tqs.joyride.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.operator.VehicleCategory;

@Repository
public interface TripRepository extends JpaRepository<Trip, UUID> {

    /**
     * Scheduled trips that start at {@code notBefore} or later and, when given, before {@code before}, matching the
     * other filters when they are not null ({@code departurePoint} is a hub name, ignoring case), soonest first,
     * with the seats taken by their active bookings.
     */
    // TODO SCRUM-58: replace with the real @Query (TDD skeleton; TripRepositoryIT defines what it returns)
    default List<TripSearchRow> searchAvailable(Instant notBefore, Instant before, UUID companyId,
            VehicleCategory vehicleType, String departurePoint) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
