package ua.tqs.joyride.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.ComponentOutage;
import ua.tqs.joyride.service.health.SystemComponent;

@Repository
public interface ComponentOutageRepository extends JpaRepository<ComponentOutage, UUID> {

    /** The outage of this component that has not ended, if it is down (SCRUM-46). */
    Optional<ComponentOutage> findByComponentAndEndedAtIsNull(SystemComponent component);

    /** The latest outages, newest first (SCRUM-46 AC5). */
    List<ComponentOutage> findTop50ByOrderByStartedAtDesc();
}
