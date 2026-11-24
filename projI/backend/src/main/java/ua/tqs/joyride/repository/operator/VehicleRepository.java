package ua.tqs.joyride.repository.operator;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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

    /** The vehicles kept at a hub, by code, with their status and type loaded in the same query (SCRUM-56). */
    @EntityGraph(attributePaths = {"status", "type"})
    List<Vehicle> findByHubIdOrderByCodeAsc(UUID hubId);

    /**
     * The vehicle, locked until the end of the transaction ({@code SELECT ... FOR UPDATE}): two assignments of the same
     * vehicle then check its other trips one after the other, so it never ends up on two overlapping trips (SCRUM-56).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from Vehicle v where v.id = :id")
    Optional<Vehicle> findByIdForUpdate(@Param("id") UUID id);
}
