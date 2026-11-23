package ua.tqs.joyride.repository.operator;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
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
    @EntityGraph(attributePaths = {"vehicle", "status"})
    List<MaintenanceTicket> findByCompanyIdAndStatusStatusInOrderBySlaDeadlineAsc(UUID companyId,
            Collection<MaintenanceTicketState> states);
}
