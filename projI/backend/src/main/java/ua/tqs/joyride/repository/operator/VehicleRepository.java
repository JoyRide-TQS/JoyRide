package ua.tqs.joyride.repository.operator;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.operator.Vehicle;

@Repository
public interface VehicleRepository extends JpaRepository<Vehicle, UUID> {

    long countByHubId(UUID hubId);

    /** Vehicle codes are unique on the platform, in every company, ignoring case (SCRUM-52). */
    boolean existsByCodeIgnoreCase(String code);

    /** The fleet of a company, with each vehicle's status and type loaded in the same query. */
    @EntityGraph(attributePaths = {"status", "type"})
    List<Vehicle> findByCompanyIdOrderByCodeAsc(UUID companyId);
}
