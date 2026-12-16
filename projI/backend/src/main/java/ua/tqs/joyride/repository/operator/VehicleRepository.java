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

    /**
     * The vehicles with this code, ignoring case: how the fleet telemetry names a vehicle (SCRUM-264). The code is
     * unique, but only the service checks it, so the list may hold more than one. Locked until the end of the
     * transaction ({@code SELECT ... FOR UPDATE}): two messages of the same vehicle are applied one after the other, so
     * an older one never overwrites a newer one and the fault columns are always written together.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from Vehicle v where upper(v.code) = upper(:code)")
    List<Vehicle> findAllByCodeForUpdate(@Param("code") String code);

    /**
     * Every vehicle with a code that is not retired, by code, with its status and hub loaded in the same query: the
     * fleet the simulator's scenario must have (SCRUM-429). A retired vehicle left the fleet and reports nothing.
     */
    @EntityGraph(attributePaths = {"status", "hub"})
    @Query("""
            select v from Vehicle v left join v.status s
            where v.code is not null and (s is null or s.status <> ua.tqs.joyride.entity.operator.VehicleState.RETIRED)
            order by v.code, v.id""")
    List<Vehicle> findAllWithCodeForScenario();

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

    /**
     * The company's vehicles by code, only the hub's when hubId is not null, with their status, type and hub loaded in
     * the same query (the operator's dashboard, SCRUM-69).
     */
    @EntityGraph(attributePaths = {"status", "type", "hub"})
    @Query("""
            select v from Vehicle v where v.company.id = :companyId and (:hubId is null or v.hub.id = :hubId)
            order by v.code, v.id
            """)
    List<Vehicle> findOfCompanyAtHub(@Param("companyId") UUID companyId, @Param("hubId") UUID hubId);
}
