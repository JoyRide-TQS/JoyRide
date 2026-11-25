package ua.tqs.joyride.service.operator;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.OperatorDashboardResponse;
import ua.tqs.joyride.dto.operator.OperatorDashboardResponse.DashboardTicket;
import ua.tqs.joyride.dto.operator.OperatorDashboardResponse.DashboardTrip;
import ua.tqs.joyride.dto.operator.OperatorDashboardResponse.DashboardVehicle;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleType;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.TripBookedSeats;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.service.tourist.BookingService;

/**
 * The operator's dashboard (SCRUM-69): the company's vehicles and their count per state, today's and future trips
 * with their booked seats, and its active maintenance tickets, optionally of one hub only. It only reads, with one
 * query per section whatever the amount of data.
 */
@Service
public class OperatorDashboardService {

    private static final Set<MaintenanceTicketState> ACTIVE_TICKETS = EnumSet.of(MaintenanceTicketState.OPEN,
            MaintenanceTicketState.ASSIGNED, MaintenanceTicketState.IN_PROGRESS);

    private final VehicleRepository vehicles;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final MaintenanceTicketRepository tickets;
    private final HubRepository hubs;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    public OperatorDashboardService(VehicleRepository vehicles, TripRepository trips, BookingRepository bookings,
            MaintenanceTicketRepository tickets, HubRepository hubs, CurrentUserProvider currentUser, Clock clock) {
        this.vehicles = vehicles;
        this.trips = trips;
        this.bookings = bookings;
        this.tickets = tickets;
        this.hubs = hubs;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * The dashboard of the operator's company; only the data of the hub when hubId is not null (AC12). RETIRED
     * vehicles are counted, but listed only when includeRetired is true (AC5, AC6).
     */
    @Transactional(readOnly = true)
    public OperatorDashboardResponse dashboard(UUID hubId, boolean includeRetired) {
        UUID companyId = operatorCompanyId();
        if (hubId != null) {
            ensureOwnHub(hubId, companyId);
        }
        Instant now = clock.instant();
        Instant tomorrow = OperatorDashboardRules.startOfTomorrow(now);

        List<Vehicle> fleet = vehicles.findOfCompanyAtHub(companyId, hubId);
        List<Trip> today = trips.findOfCompanyStartingBetween(companyId, hubId,
                OperatorDashboardRules.startOfToday(now), tomorrow);
        List<Trip> future = trips.findScheduledOfCompanyFrom(companyId, hubId, tomorrow);
        Map<UUID, Long> seats = bookedSeats(today, future, now);

        return new OperatorDashboardResponse(
                OperatorDashboardRules.countByState(fleet.stream().map(OperatorDashboardService::stateOf).toList()),
                fleet.stream().filter(vehicle -> includeRetired || stateOf(vehicle) != VehicleState.RETIRED)
                        .map(OperatorDashboardService::toVehicle).toList(),
                today.stream().map(trip -> toTrip(trip, seats)).toList(),
                future.stream().map(trip -> toTrip(trip, seats)).toList(),
                tickets.findOfCompanyAtHub(companyId, hubId, ACTIVE_TICKETS).stream()
                        .map(ticket -> toTicket(ticket, now)).toList());
    }

    private UUID operatorCompanyId() {
        UUID companyId = currentUser.currentUser().companyId();
        if (companyId == null) {
            throw new ForbiddenException("Only operators can open the operator dashboard.");
        }
        return companyId;
    }

    private void ensureOwnHub(UUID hubId, UUID companyId) {
        Hub hub = hubs.findById(hubId)
                .orElseThrow(() -> new ResourceNotFoundException("Hub " + hubId + " not found."));
        if (!hub.getCompany().getId().equals(companyId)) {
            throw new ForbiddenException("The hub belongs to another company.");
        }
    }

    private Map<UUID, Long> bookedSeats(List<Trip> today, List<Trip> future, Instant now) {
        Set<UUID> tripIds = Stream.concat(today.stream(), future.stream()).map(Trip::getId)
                .collect(Collectors.toSet());
        if (tripIds.isEmpty()) {
            return Map.of();
        }
        return bookings.bookedSeatsOnTrips(tripIds, now.minus(BookingService.TIME_TO_PAY)).stream()
                .collect(Collectors.toMap(TripBookedSeats::tripId, TripBookedSeats::seats));
    }

    private static VehicleState stateOf(Vehicle vehicle) {
        return vehicle.getStatus().getStatus();
    }

    private static DashboardVehicle toVehicle(Vehicle vehicle) {
        Hub hub = vehicle.getHub();
        VehicleType type = vehicle.getType();
        return new DashboardVehicle(vehicle.getId(), vehicle.getCode(), type == null ? null : type.getType(),
                stateOf(vehicle), hub == null ? null : hub.getId(), hub == null ? null : hub.getName(),
                vehicle.getEnergyLevel(), vehicle.getLastTelemetryAt());
    }

    private static DashboardTrip toTrip(Trip trip, Map<UUID, Long> seats) {
        TripState state = trip.getStatus().getStatus();
        Vehicle vehicle = trip.getVehicle();
        Driver driver = trip.getDriver();
        Hub hub = trip.getHub();
        return new DashboardTrip(trip.getId(), trip.getTitle(), trip.getScheduledStart(), trip.getScheduledEnd(),
                state, seats.getOrDefault(trip.getId(), 0L).intValue(), trip.getCapacity(),
                hub == null ? null : hub.getId(), hub == null ? null : hub.getName(),
                vehicle == null ? null : vehicle.getId(), vehicle == null ? null : vehicle.getCode(),
                driver == null ? null : driver.getId(),
                driver == null ? null : driver.getFname() + " " + driver.getLname(),
                OperatorDashboardRules.missingVehicle(state, vehicle != null),
                OperatorDashboardRules.missingDriver(state, driver != null));
    }

    private static DashboardTicket toTicket(MaintenanceTicket ticket, Instant now) {
        MaintenanceTicketState state = ticket.getStatus().getStatus();
        Vehicle vehicle = ticket.getVehicle();
        return new DashboardTicket(ticket.getId(), ticket.getTitle(), vehicle.getId(), vehicle.getCode(), state,
                ticket.getPriority(), OperatorDashboardRules.isAssigned(state), ticket.getSlaDeadline(),
                MaintenanceSla.isOverdue(ticket.getSlaDeadline(), now));
    }
}
