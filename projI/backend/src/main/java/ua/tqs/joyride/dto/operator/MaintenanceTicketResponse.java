package ua.tqs.joyride.dto.operator;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.operator.MaintenanceOutcome;
import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.service.operator.MaintenanceSla;
import ua.tqs.joyride.service.operator.MaintenanceTicketLifecycle;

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
        @Schema(description = "An open ticket past its deadline; exactly at the deadline is still on time (BR30). "
                + "A closed or cancelled ticket is never overdue: see slaMet")
        boolean overdue,
        @Schema(description = "When the ticket was closed; null while open, and for a cancelled ticket")
        Instant closedAt,
        @Schema(description = "Whether the ticket was closed by its SLA deadline (BR30); null until it is closed")
        Boolean slaMet,
        @Schema(description = "Whether the vehicle was repaired; null until the ticket is closed")
        MaintenanceOutcome outcome,
        @Schema(description = "The vehicle's state now, e.g. AVAILABLE once its last open ticket is closed")
        VehicleState vehicleState) {

    public static MaintenanceTicketResponse from(MaintenanceTicket ticket, Instant now) {
        Vehicle vehicle = ticket.getVehicle();
        return new MaintenanceTicketResponse(ticket.getId(), vehicle.getId(), vehicle.getCode(), ticket.getTitle(),
                ticket.getDescription(), ticket.getPriority(), ticket.getStatus().getStatus(), ticket.getOpenedAt(),
                ticket.getSlaDeadline(),
                MaintenanceTicketLifecycle.isOpen(ticket.getStatus().getStatus())
                        && MaintenanceSla.isOverdue(ticket.getSlaDeadline(), now),
                ticket.getClosedAt(), ticket.getSlaMet(), ticket.getOutcome(), vehicle.getStatus().getStatus());
    }
}
