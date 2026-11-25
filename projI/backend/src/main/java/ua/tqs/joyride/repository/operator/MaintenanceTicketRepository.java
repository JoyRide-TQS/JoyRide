package ua.tqs.joyride.repository.operator;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;

@Repository
public interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, UUID> {

    /** Whether the vehicle has a ticket in one of these states (e.g. the open ones). */
    boolean existsByVehicleIdAndStatusStatusIn(UUID vehicleId, Collection<MaintenanceTicketState> states);

    /**
     * A company's tickets in these states, the most urgent first, with each ticket's vehicle and status loaded in the
     * same query (SCRUM-66).
     */
    @EntityGraph(attributePaths = {"vehicle", "vehicle.status", "status"})
    List<MaintenanceTicket> findByCompanyIdAndStatusStatusInOrderBySlaDeadlineAsc(UUID companyId,
            Collection<MaintenanceTicketState> states);

    /** The vehicle's tickets in these states, e.g. its other open tickets when one is closed (SCRUM-67). */
    List<MaintenanceTicket> findByVehicleIdAndStatusStatusIn(UUID vehicleId, Collection<MaintenanceTicketState> states);

    /**
     * The ticket's vehicle and company, read without loading (or locking) the ticket, so the vehicle can be locked
     * before the ticket (SCRUM-67).
     */
    @Query("select new ua.tqs.joyride.repository.operator.MaintenanceTicketOwner(t.vehicle.id, t.company.id) "
            + "from MaintenanceTicket t where t.id = :id")
    Optional<MaintenanceTicketOwner> findOwnerById(@Param("id") UUID id);

    /**
     * The ticket, locked until the end of the transaction ({@code SELECT ... FOR UPDATE}): two operators changing it
     * at once do it one after the other, so a ticket is never closed twice (SCRUM-67).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from MaintenanceTicket t where t.id = :id")
    Optional<MaintenanceTicket> findByIdForUpdate(@Param("id") UUID id);

    /**
     * The company's tickets in these states, the earliest SLA deadline first, only those of the hub's vehicles when
     * hubId is not null, with each ticket's vehicle and status loaded in the same query (SCRUM-69).
     */
    @EntityGraph(attributePaths = {"vehicle", "status"})
    @Query("""
            select t from MaintenanceTicket t where t.company.id = :companyId
                and (:hubId is null or t.vehicle.hub.id = :hubId) and t.status.status in :states
            order by t.slaDeadline, t.id
            """)
    List<MaintenanceTicket> findOfCompanyAtHub(@Param("companyId") UUID companyId, @Param("hubId") UUID hubId,
            @Param("states") Collection<MaintenanceTicketState> states);
}
