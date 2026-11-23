package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.service.operator.MaintenanceTicketLifecycle;

/**
 * The maintenance ticket lifecycle (SCRUM-67, the PO's diagram): OPEN -> ASSIGNED (the "assigned" box ticked) ->
 * IN_PROGRESS (the repair starts) -> CLOSED; an assigned ticket goes back to OPEN when the box is unticked (agreed with
 * the PO); OPEN and ASSIGNED tickets can be cancelled (a duplicate or invalid report). Closed and cancelled tickets
 * never change again.
 */
class MaintenanceTicketLifecycleTest {

    /** Every transition the lifecycle allows. */
    private static final Set<String> ALLOWED = Set.of(
            "OPEN->ASSIGNED", "ASSIGNED->OPEN", "ASSIGNED->IN_PROGRESS", "IN_PROGRESS->CLOSED",
            "OPEN->CANCELLED", "ASSIGNED->CANCELLED");

    @Nested
    class AllowedTransitions {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
            "OPEN,        ASSIGNED",    // assigned to a technician
            "ASSIGNED,    OPEN",        // the box is unticked
            "ASSIGNED,    IN_PROGRESS", // the technician starts work
            "IN_PROGRESS, CLOSED",      // AC1, AC5: repaired, or not repairable
            "OPEN,        CANCELLED",   // duplicate or invalid report
            "ASSIGNED,    CANCELLED",
        })
        void areAccepted(MaintenanceTicketState from, MaintenanceTicketState to) {
            assertThatCode(() -> MaintenanceTicketLifecycle.ensureCanChange(from, to)).doesNotThrowAnyException();
        }
    }

    @Nested
    class RefusedTransitions {

        @ParameterizedTest(name = "{0} -> {1}")
        @MethodSource("ua.tqs.joyride.unit.operator.MaintenanceTicketLifecycleTest#refusedTransitions")
        void everyOtherTransitionIsRefused(MaintenanceTicketState from, MaintenanceTicketState to) {
            assertThatThrownBy(() -> MaintenanceTicketLifecycle.ensureCanChange(from, to))
                    .isInstanceOf(BusinessRuleException.class);
        }

        @ParameterizedTest
        @EnumSource(value = MaintenanceTicketState.class, names = {"OPEN", "ASSIGNED"})
        void onlyATicketInProgressCanBeClosed(MaintenanceTicketState from) { // AC6
            assertThatThrownBy(() -> MaintenanceTicketLifecycle.ensureCanChange(from, MaintenanceTicketState.CLOSED))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("Only a ticket in progress can be closed; this ticket is " + from + ".");
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
            "CLOSED,    CLOSED",
            "CLOSED,    OPEN",
            "CLOSED,    CANCELLED",
            "CANCELLED, CLOSED",
            "CANCELLED, ASSIGNED",
        })
        void aClosedOrCancelledTicketNeverChanges(MaintenanceTicketState from, MaintenanceTicketState to) { // AC7
            assertThatThrownBy(() -> MaintenanceTicketLifecycle.ensureCanChange(from, to))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The ticket is " + from + ", so it can't change state.");
        }

        @ParameterizedTest
        @EnumSource(value = MaintenanceTicketState.class, names = {"OPEN", "ASSIGNED", "IN_PROGRESS"})
        void refusesTheStateTheTicketAlreadyHas(MaintenanceTicketState state) {
            assertThatThrownBy(() -> MaintenanceTicketLifecycle.ensureCanChange(state, state))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The ticket is already " + state + ".");
        }

        @Test
        void aTicketInProgressCannotBeCancelled() { // the PO's diagram: only OPEN or ASSIGNED
            assertThatThrownBy(() -> MaintenanceTicketLifecycle.ensureCanChange(
                    MaintenanceTicketState.IN_PROGRESS, MaintenanceTicketState.CANCELLED))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("Only an open or assigned ticket can be cancelled; this ticket is IN_PROGRESS.");
        }

        @Test
        void onlyAnAssignedTicketCanStart() {
            assertThatThrownBy(() -> MaintenanceTicketLifecycle.ensureCanChange(
                    MaintenanceTicketState.OPEN, MaintenanceTicketState.IN_PROGRESS))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("Only an assigned ticket can be started; this ticket is OPEN.");
        }

        @Test
        void aTicketInProgressCannotBeUnassigned() {
            assertThatThrownBy(() -> MaintenanceTicketLifecycle.ensureCanChange(
                    MaintenanceTicketState.IN_PROGRESS, MaintenanceTicketState.OPEN))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("Only an assigned ticket can be unassigned; this ticket is IN_PROGRESS.");
        }

        @Test
        void aTicketInProgressCannotBeAssignedAgain() {
            assertThatThrownBy(() -> MaintenanceTicketLifecycle.ensureCanChange(
                    MaintenanceTicketState.IN_PROGRESS, MaintenanceTicketState.ASSIGNED))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("Only an open ticket can be assigned; this ticket is IN_PROGRESS.");
        }
    }

    /** Every pair of states that is not in {@link #ALLOWED}. */
    static Stream<Arguments> refusedTransitions() {
        List<Arguments> refused = new ArrayList<>();
        for (MaintenanceTicketState from : MaintenanceTicketState.values()) {
            for (MaintenanceTicketState to : MaintenanceTicketState.values()) {
                if (!ALLOWED.contains(from + "->" + to)) {
                    refused.add(Arguments.of(from, to));
                }
            }
        }
        return refused.stream();
    }
}
