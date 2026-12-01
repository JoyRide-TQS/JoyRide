package ua.tqs.joyride.repository.health;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.health.ComponentOutage;
import ua.tqs.joyride.service.health.SystemComponent;

@Repository
public interface ComponentOutageRepository extends JpaRepository<ComponentOutage, UUID> {

    /** The outage of this component that has not ended, if it is down (SCRUM-46). */
    Optional<ComponentOutage> findByComponentAndEndedAtIsNull(SystemComponent component);

    /**
     * The outages that had not ended at this instant, or are still going on, newest first (SCRUM-46 AC5): those of a
     * window of the System Health page. At most 200.
     */
    List<ComponentOutage> findTop200ByEndedAtIsNullOrEndedAtGreaterThanEqualOrderByStartedAtDesc(Instant since);
}
