package ua.tqs.joyride.repository.operator;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.MaintenanceTicketStatus;

@Repository
public interface MaintenanceTicketStatusRepository extends JpaRepository<MaintenanceTicketStatus, UUID> {

    Optional<MaintenanceTicketStatus> findByStatus(MaintenanceTicketState status);
}
