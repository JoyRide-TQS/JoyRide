package ua.tqs.joyride.repository.tourist;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.tourist.Itinerary;
import ua.tqs.joyride.entity.tourist.ItineraryState;

/** Itineraries; a tourist only ever reaches their own ones, so another tourist's are not found (SCRUM-60). */
@Repository
public interface ItineraryRepository extends JpaRepository<Itinerary, UUID> {

    /** The user's itinerary in this state; there is at most one {@code DRAFT} per user. */
    Optional<Itinerary> findByUserIdAndStatus(UUID userId, ItineraryState status);

    boolean existsByUserIdAndStatus(UUID userId, ItineraryState status);

    Optional<Itinerary> findByIdAndUserId(UUID id, UUID userId);
}
