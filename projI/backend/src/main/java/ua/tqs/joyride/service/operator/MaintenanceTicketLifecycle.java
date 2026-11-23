package ua.tqs.joyride.service.operator;

import static ua.tqs.joyride.entity.operator.MaintenanceTicketState.ASSIGNED;
import static ua.tqs.joyride.entity.operator.MaintenanceTicketState.CANCELLED;
import static ua.tqs.joyride.entity.operator.MaintenanceTicketState.CLOSED;
import static ua.tqs.joyride.entity.operator.MaintenanceTicketState.IN_PROGRESS;
import static ua.tqs.joyride.entity.operator.MaintenanceTicketState.OPEN;

import java.util.Map;
import java.util.Set;

import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.exception.BusinessRuleException;

/**
 * The maintenance ticket lifecycle (SCRUM-67, the PO's diagram): OPEN -> ASSIGNED (assigned to a technician) ->
 * IN_PROGRESS (the repair starts) -> CLOSED; an assigned ticket goes back to OPEN when it is unassigned (agreed with the
 * PO); a duplicate or invalid report is cancelled while OPEN or ASSIGNED. Closed and cancelled tickets never change.
 */
public final class MaintenanceTicketLifecycle {

    /** For each state a ticket can get, the states it may come from. */
    private static final Map<MaintenanceTicketState, Set<MaintenanceTicketState>> TRANSITIONS = Map.of(
            OPEN, Set.of(ASSIGNED),
            ASSIGNED, Set.of(OPEN),
            IN_PROGRESS, Set.of(ASSIGNED),
            CLOSED, Set.of(IN_PROGRESS),
            CANCELLED, Set.of(OPEN, ASSIGNED));

    /** Why a ticket can't get each state from any other state; {@code %s} is its current state. */
    private static final Map<MaintenanceTicketState, String> REFUSALS = Map.of(
            OPEN, "Only an assigned ticket can be unassigned; this ticket is %s.",
            ASSIGNED, "Only an open ticket can be assigned; this ticket is %s.",
            IN_PROGRESS, "Only an assigned ticket can be started; this ticket is %s.",
            CLOSED, "Only a ticket in progress can be closed; this ticket is %s.",
            CANCELLED, "Only an open or assigned ticket can be cancelled; this ticket is %s.");

    private MaintenanceTicketLifecycle() {
    }

    /** A ticket is open until it is closed or cancelled. */
    public static boolean isOpen(MaintenanceTicketState state) {
        return state != CLOSED && state != CANCELLED;
    }

    public static void ensureCanChange(MaintenanceTicketState from, MaintenanceTicketState to) {
        if (!isOpen(from)) {
            throw new BusinessRuleException("The ticket is " + from + ", so it can't change state.");
        }
        if (from == to) {
            throw new BusinessRuleException("The ticket is already " + from + ".");
        }
        if (!TRANSITIONS.get(to).contains(from)) {
            throw new BusinessRuleException(REFUSALS.get(to).formatted(from));
        }
    }
}
