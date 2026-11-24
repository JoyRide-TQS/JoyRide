package ua.tqs.joyride.dto.operator;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import ua.tqs.joyride.entity.operator.MaintenanceOutcome;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;

/** The state an operator gives a maintenance ticket (SCRUM-67), following its lifecycle. */
public record MaintenanceTicketStateRequest(
        @Schema(example = "CLOSED", description = "ASSIGNED (assigned to a technician), OPEN (unassigned), "
                + "IN_PROGRESS (the repair starts), CLOSED (only from IN_PROGRESS) or CANCELLED (from OPEN or "
                + "ASSIGNED)")
        @NotNull MaintenanceTicketState state,

        @Schema(example = "REPAIRED", description = "Required to close: REPAIRED makes the vehicle AVAILABLE once it "
                + "has no other open ticket; NOT_REPAIRABLE retires it and closes its other open tickets. Ignored "
                + "otherwise")
        MaintenanceOutcome outcome) {
}
