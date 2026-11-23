package ua.tqs.joyride.dto.operator;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.service.operator.MaintenanceSla;

/** A maintenance ticket of the operator's company, with its SLA deadline (SCRUM-66). */
public record MaintenanceTicketResponse(
        UUID id,
        UUID vehicleId,
        String vehicleCode,
        String title,
        String description,
        MaintenancePriority priority,
        MaintenanceTicketState state,
        Instant openedAt,
        Instant slaDeadline,
        @Schema(description = "The deadline has passed; exactly at the deadline is still on time (BR30)")
        boolean overdue) {

    public static MaintenanceTicketResponse from(MaintenanceTicket ticket, Instant now) {
        Vehicle vehicle = ticket.getVehicle();
        return new MaintenanceTicketResponse(ticket.getId(), vehicle.getId(), vehicle.getCode(), ticket.getTitle(),
                ticket.getDescription(), ticket.getPriority(), ticket.getStatus().getStatus(), ticket.getOpenedAt(),
                ticket.getSlaDeadline(), MaintenanceSla.isOverdue(ticket.getSlaDeadline(), now));
    }
}
