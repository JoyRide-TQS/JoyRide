package ua.tqs.joyride.service.operator;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.VehicleState;

/**
 * The pure rules of the operator's dashboard (SCRUM-69). "Today" is the calendar day of the platform's time zone
 * (Lisbon: GMT in winter, WEST in summer), from its midnight to the next.
 */
public final class OperatorDashboardRules {

    private OperatorDashboardRules() {
    }

    public static Instant startOfToday(Instant now) {
        return today(now).atStartOfDay(ClockConfig.PLATFORM_ZONE).toInstant();
    }

    public static Instant startOfTomorrow(Instant now) {
        return today(now).plusDays(1).atStartOfDay(ClockConfig.PLATFORM_ZONE).toInstant();
    }

    /** AC7: a trip of today, whatever its state, is one scheduled to start today. */
    public static boolean isToday(Instant scheduledStart, Instant now) {
        return !scheduledStart.isBefore(startOfToday(now)) && scheduledStart.isBefore(startOfTomorrow(now));
    }

    /** AC8: a future trip is a SCHEDULED one that starts tomorrow or later. */
    public static boolean isFuture(Instant scheduledStart, TripState state, Instant now) {
        return state == TripState.SCHEDULED && !scheduledStart.isBefore(startOfTomorrow(now));
    }

    /** AC9: only a scheduled trip can still get a vehicle, so only a scheduled one is flagged without it. */
    public static boolean missingVehicle(TripState state, boolean hasVehicle) {
        return state == TripState.SCHEDULED && !hasVehicle;
    }

    /** AC9: as {@link #missingVehicle}, for the driver. */
    public static boolean missingDriver(TripState state, boolean hasDriver) {
        return state == TripState.SCHEDULED && !hasDriver;
    }

    /** AC3: the number of vehicles in each state, every state included (0 when none), in the states' order. */
    public static Map<VehicleState, Long> countByState(Collection<VehicleState> states) {
        Map<VehicleState, Long> counts = new EnumMap<>(VehicleState.class);
        for (VehicleState state : VehicleState.values()) {
            counts.put(state, 0L);
        }
        for (VehicleState state : states) {
            counts.merge(state, 1L, Long::sum);
        }
        return counts;
    }

    /**
     * AC10: there are no technician records; a ticket is assigned to one from ASSIGNED on (SCRUM-67), so also while
     * the repair is IN_PROGRESS.
     */
    public static boolean isAssigned(MaintenanceTicketState state) {
        return state == MaintenanceTicketState.ASSIGNED || state == MaintenanceTicketState.IN_PROGRESS;
    }

    private static LocalDate today(Instant now) {
        return LocalDate.ofInstant(now, ClockConfig.PLATFORM_ZONE);
    }
}
