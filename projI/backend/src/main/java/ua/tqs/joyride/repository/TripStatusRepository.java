package ua.tqs.joyride.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;

@Repository
public interface TripStatusRepository extends JpaRepository<TripStatus, UUID> {

    Optional<TripStatus> findByStatus(TripState status);
}
