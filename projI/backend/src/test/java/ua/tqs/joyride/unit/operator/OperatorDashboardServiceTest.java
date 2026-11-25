package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.config.ClockConfig;
import ua.tqs.joyride.dto.operator.OperatorDashboardResponse;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.MaintenanceTicketStatus;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleStatus;
import ua.tqs.joyride.entity.operator.VehicleType;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.tourist.BookingRepository;
import ua.tqs.joyride.repository.tourist.TripBookedSeats;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.operator.OperatorDashboardService;

/**
 * The operator's dashboard (SCRUM-69), with the repositories mocked: who may open it, the hub filter, the day's
 * window, the booked seats and how each section is built. The queries themselves run in
 * {@code OperatorDashboardControllerIT}.
 */
@ExtendWith(MockitoExtension.class)
class OperatorDashboardServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant TODAY = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant TOMORROW = Instant.parse("2026-12-02T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private VehicleRepository vehicles;

    @Mock
    private TripRepository trips;

    @Mock
    private BookingRepository bookings;

    @Mock
    private MaintenanceTicketRepository tickets;

    @Mock
    private HubRepository hubs;

    @Mock
    private CurrentUserProvider currentUser;

    private OperatorDashboardService service;
    private Company company;
    private Hub hub;

    @BeforeEach
    void setUp() {
        service = new OperatorDashboardService(vehicles, trips, bookings, tickets, hubs, currentUser,
                Clock.fixed(NOW, ClockConfig.PLATFORM_ZONE));
        company = withId(new Company());
        hub = withId(new Hub());
        hub.setName("Harbour");
        hub.setCompany(company);
    }

    @Nested
    class Access {

        @Test
        void refusesAUserWithoutACompany() { // AC2
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.dashboard(null, false)).isInstanceOf(ForbiddenException.class);
            verify(vehicles, never()).findOfCompanyAtHub(any(), any());
        }

        @Test
        void refusesAHubThatDoesNotExist() {
            logInAsOperator();
            UUID unknown = UUID.randomUUID();
            when(hubs.findById(unknown)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.dashboard(unknown, false))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void refusesAHubOfAnotherCompany() {
            logInAsOperator();
            Hub theirs = withId(new Hub());
            theirs.setCompany(withId(new Company()));
            when(hubs.findById(theirs.getId())).thenReturn(Optional.of(theirs));

            assertThatThrownBy(() -> service.dashboard(theirs.getId(), false))
                    .isInstanceOf(ForbiddenException.class);
            verify(vehicles, never()).findOfCompanyAtHub(any(), any());
        }
    }

    @Test
    void readsTheChosenHubsDataForTodayAndLater() { // AC7, AC8, AC12
        logInAsOperator();
        when(hubs.findById(hub.getId())).thenReturn(Optional.of(hub));

        OperatorDashboardResponse dashboard = service.dashboard(hub.getId(), false);

        verify(vehicles).findOfCompanyAtHub(company.getId(), hub.getId());
        verify(trips).findOfCompanyStartingBetween(company.getId(), hub.getId(), TODAY, TOMORROW);
        verify(trips).findScheduledOfCompanyFrom(company.getId(), hub.getId(), TOMORROW);
        verify(tickets).findOfCompanyAtHub(eq(company.getId()), eq(hub.getId()), eq(Set.of(
                MaintenanceTicketState.OPEN, MaintenanceTicketState.ASSIGNED, MaintenanceTicketState.IN_PROGRESS)));
        verify(bookings, never()).bookedSeatsOnTrips(anyCollection(), any()); // no trips, no query
        assertThat(dashboard.vehicles()).isEmpty();
        assertThat(dashboard.vehicleCounts()).hasSize(VehicleState.values().length);
    }

    @Test
    void countsRetiredVehiclesButListsThemOnlyWhenAsked() { // AC3, AC5, AC6
        logInAsOperator();
        Vehicle available = vehicle("AV-01", VehicleState.AVAILABLE);
        Vehicle retired = vehicle("RT-01", VehicleState.RETIRED);
        when(vehicles.findOfCompanyAtHub(company.getId(), null)).thenReturn(List.of(available, retired));

        OperatorDashboardResponse hidden = service.dashboard(null, false);
        OperatorDashboardResponse shown = service.dashboard(null, true);

        assertThat(hidden.vehicleCounts()).containsEntry(VehicleState.RETIRED, 1L)
                .containsEntry(VehicleState.AVAILABLE, 1L);
        assertThat(hidden.vehicles()).extracting(OperatorDashboardResponse.DashboardVehicle::code)
                .containsExactly("AV-01");
        assertThat(shown.vehicles()).extracting(OperatorDashboardResponse.DashboardVehicle::code)
                .containsExactly("AV-01", "RT-01");
        verify(hubs, never()).findById(any());
    }

    @Test
    void mapsAVehicleWithItsHubAndTelemetry() { // AC4
        logInAsOperator();
        Vehicle boat = vehicle("BOAT-01", VehicleState.AVAILABLE);
        Vehicle loose = vehicle("LOOSE-01", VehicleState.INACTIVE);
        loose.setHub(null);
        loose.setType(null);
        when(vehicles.findOfCompanyAtHub(company.getId(), null)).thenReturn(List.of(boat, loose));

        OperatorDashboardResponse dashboard = service.dashboard(null, false);

        OperatorDashboardResponse.DashboardVehicle first = dashboard.vehicles().getFirst();
        assertThat(first.type()).isEqualTo(VehicleCategory.MOLICEIRO);
        assertThat(first.hubId()).isEqualTo(hub.getId());
        assertThat(first.hubName()).isEqualTo("Harbour");
        assertThat(first.energyLevel()).isEqualByComparingTo("80");
        assertThat(first.lastTelemetryAt()).isEqualTo(NOW);
        OperatorDashboardResponse.DashboardVehicle second = dashboard.vehicles().get(1);
        assertThat(second.type()).isNull();
        assertThat(second.hubId()).isNull();
        assertThat(second.hubName()).isNull();
    }

    @Test
    void addsTheBookedSeatsAndFlagsToEachTrip() { // AC7, AC8, AC9
        logInAsOperator();
        Vehicle boat = vehicle("BOAT-01", VehicleState.RESERVED);
        Driver ana = withId(new Driver());
        ana.setFname("Ana");
        ana.setLname("Sample");
        Trip today = trip("Today", TripState.SCHEDULED, boat, null);
        Trip unassigned = trip("Unassigned", TripState.SCHEDULED, null, ana);
        Trip later = trip("Later", TripState.SCHEDULED, boat, ana);
        later.setHub(null);
        when(trips.findOfCompanyStartingBetween(company.getId(), null, TODAY, TOMORROW))
                .thenReturn(List.of(today, unassigned));
        when(trips.findScheduledOfCompanyFrom(company.getId(), null, TOMORROW)).thenReturn(List.of(later));
        when(bookings.bookedSeatsOnTrips(Set.of(today.getId(), unassigned.getId(), later.getId()),
                NOW.minusSeconds(15 * 60L)))
                .thenReturn(List.of(new TripBookedSeats(today.getId(), 7L)));

        OperatorDashboardResponse dashboard = service.dashboard(null, false);

        OperatorDashboardResponse.DashboardTrip first = dashboard.todayTrips().getFirst();
        assertThat(first.bookedSeats()).isEqualTo(7);
        assertThat(first.capacity()).isEqualTo(20);
        assertThat(first.vehicleCode()).isEqualTo("BOAT-01");
        assertThat(first.driverName()).isNull();
        assertThat(first.missingVehicle()).isFalse();
        assertThat(first.missingDriver()).isTrue();
        assertThat(first.hubName()).isEqualTo("Harbour");
        OperatorDashboardResponse.DashboardTrip second = dashboard.todayTrips().get(1);
        assertThat(second.bookedSeats()).isZero();
        assertThat(second.vehicleId()).isNull();
        assertThat(second.driverName()).isEqualTo("Ana Sample");
        assertThat(second.missingVehicle()).isTrue();
        OperatorDashboardResponse.DashboardTrip future = dashboard.futureTrips().getFirst();
        assertThat(future.title()).isEqualTo("Later");
        assertThat(future.hubId()).isNull();
        assertThat(future.missingVehicle()).isFalse();
        assertThat(future.missingDriver()).isFalse();
    }

    @Test
    void marksAssignedAndOverdueTickets() { // AC10, AC11
        logInAsOperator();
        Vehicle boat = vehicle("BOAT-01", VehicleState.UNDER_MAINTENANCE);
        MaintenanceTicket overdue = ticket(boat, MaintenanceTicketState.OPEN, NOW.minusSeconds(1));
        MaintenanceTicket onTime = ticket(boat, MaintenanceTicketState.IN_PROGRESS, NOW);
        when(tickets.findOfCompanyAtHub(eq(company.getId()), isNull(), anyCollection()))
                .thenReturn(List.of(overdue, onTime));

        OperatorDashboardResponse dashboard = service.dashboard(null, false);

        assertThat(dashboard.tickets()).extracting(OperatorDashboardResponse.DashboardTicket::overdue)
                .containsExactly(true, false);
        assertThat(dashboard.tickets()).extracting(OperatorDashboardResponse.DashboardTicket::assigned)
                .containsExactly(false, true);
        assertThat(dashboard.tickets().getFirst().vehicleCode()).isEqualTo("BOAT-01");
        assertThat(dashboard.tickets().getFirst().priority()).isEqualTo(MaintenancePriority.HIGH);
    }

    // ----- helpers -----

    private void logInAsOperator() {
        when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, company.getId(), Set.of(Role.OPERATOR)));
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }

    private Vehicle vehicle(String code, VehicleState state) {
        Vehicle vehicle = withId(new Vehicle());
        vehicle.setCode(code);
        VehicleStatus status = new VehicleStatus();
        status.setStatus(state);
        vehicle.setStatus(status);
        VehicleType type = new VehicleType();
        type.setType(VehicleCategory.MOLICEIRO);
        vehicle.setType(type);
        vehicle.setHub(hub);
        vehicle.setCompany(company);
        vehicle.setEnergyLevel(new BigDecimal("80"));
        vehicle.setLastTelemetryAt(NOW);
        return vehicle;
    }

    private Trip trip(String title, TripState state, Vehicle vehicle, Driver driver) {
        Trip trip = withId(new Trip());
        trip.setTitle(title);
        TripStatus status = new TripStatus();
        status.setStatus(state);
        trip.setStatus(status);
        trip.setScheduledStart(NOW);
        trip.setScheduledEnd(NOW.plusSeconds(3600));
        trip.setCapacity(20);
        trip.setHub(hub);
        trip.setVehicle(vehicle);
        trip.setDriver(driver);
        trip.setCompany(company);
        return trip;
    }

    private MaintenanceTicket ticket(Vehicle vehicle, MaintenanceTicketState state, Instant deadline) {
        MaintenanceTicket ticket = withId(new MaintenanceTicket());
        ticket.setVehicle(vehicle);
        ticket.setTitle("Synthetic problem");
        ticket.setPriority(MaintenancePriority.HIGH);
        MaintenanceTicketStatus status = new MaintenanceTicketStatus();
        status.setStatus(state);
        ticket.setStatus(status);
        ticket.setSlaDeadline(deadline);
        return ticket;
    }
}
