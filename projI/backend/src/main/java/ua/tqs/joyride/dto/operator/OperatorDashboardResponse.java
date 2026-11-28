package ua.tqs.joyride.dto.operator;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleType;

/**
 * The operator's dashboard (SCRUM-69): the company's vehicles, today's and future trips and active maintenance
 * tickets, as they were when it was asked for (the web UI keeps it until the operator refreshes, AC13).
 */
public record OperatorDashboardResponse(
        @Schema(description = "The number of vehicles in each state, every state included (0 when none); RETIRED "
                + "vehicles are counted even when the list hides them")
        Map<VehicleState, Long> vehicleCounts,
        @Schema(description = "The vehicles, by code; RETIRED ones only when includeRetired is true")
        List<DashboardVehicle> vehicles,
        @Schema(description = "The trips scheduled to start today (platform time zone), in every state, by scheduled "
                + "start")
        List<DashboardTrip> todayTrips,
        @Schema(description = "The SCHEDULED trips from tomorrow on, by scheduled start")
        List<DashboardTrip> futureTrips,
        @Schema(description = "The OPEN, ASSIGNED and IN_PROGRESS tickets, the earliest SLA deadline first")
        List<DashboardTicket> tickets) {

    public record DashboardVehicle(
            UUID id,
            String code,
            VehicleCategory type,
            VehicleState state,
            UUID hubId,
            String hubName,
            BigDecimal energyLevel,
            @Schema(description = "When the vehicle last sent telemetry; null if it never did")
            Instant lastTelemetryAt) {

        public static DashboardVehicle from(Vehicle vehicle) {
            Hub hub = vehicle.getHub();
            VehicleType type = vehicle.getType();
            return new DashboardVehicle(vehicle.getId(), vehicle.getCode(), type == null ? null : type.getType(),
                    vehicle.getStatus().getStatus(), hub == null ? null : hub.getId(),
                    hub == null ? null : hub.getName(), vehicle.getEnergyLevel(), vehicle.getLastTelemetryAt());
        }
    }

    public record DashboardTrip(
            UUID id,
            String title,
            Instant scheduledStart,
            Instant scheduledEnd,
            TripState state,
            @Schema(description = "Seats paid for (CONFIRMED or COMPLETED) or still held by an unpaid booking (BR15)")
            int bookedSeats,
            int capacity,
            UUID hubId,
            String hubName,
            @Schema(description = "Null until a vehicle is assigned")
            UUID vehicleId,
            String vehicleCode,
            @Schema(description = "Null until a driver is assigned")
            UUID driverId,
            String driverName,
            @Schema(description = "A SCHEDULED trip with no vehicle (AC9)")
            boolean missingVehicle,
            @Schema(description = "A SCHEDULED trip with no driver (AC9)")
            boolean missingDriver) {

        public static DashboardTrip from(Trip trip, int bookedSeats, boolean missingVehicle, boolean missingDriver) {
            Vehicle vehicle = trip.getVehicle();
            Driver driver = trip.getDriver();
            Hub hub = trip.getHub();
            return new DashboardTrip(trip.getId(), trip.getTitle(), trip.getScheduledStart(), trip.getScheduledEnd(),
                    trip.getStatus().getStatus(), bookedSeats, trip.getCapacity(),
                    hub == null ? null : hub.getId(), hub == null ? null : hub.getName(),
                    vehicle == null ? null : vehicle.getId(), vehicle == null ? null : vehicle.getCode(),
                    driver == null ? null : driver.getId(), driver == null ? null : driver.fullName(),
                    missingVehicle, missingDriver);
        }
    }

    public record DashboardTicket(
            UUID id,
            String title,
            UUID vehicleId,
            String vehicleCode,
            MaintenanceTicketState state,
            MaintenancePriority priority,
            @Schema(description = "Whether a technician took it: ASSIGNED or IN_PROGRESS (there are no technician "
                    + "records)")
            boolean assigned,
            Instant slaDeadline,
            @Schema(description = "Past its SLA deadline; exactly at it is still on time (BR30)")
            boolean overdue) {

        public static DashboardTicket from(MaintenanceTicket ticket, boolean assigned, boolean overdue) {
            Vehicle vehicle = ticket.getVehicle();
            return new DashboardTicket(ticket.getId(), ticket.getTitle(), vehicle.getId(), vehicle.getCode(),
                    ticket.getStatus().getStatus(), ticket.getPriority(), assigned, ticket.getSlaDeadline(), overdue);
        }
    }
}
