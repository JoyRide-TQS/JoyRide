package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.dto.operator.VehicleRequest;
import ua.tqs.joyride.dto.operator.VehicleResponse;
import ua.tqs.joyride.dto.operator.VehicleUpdateRequest;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleStatus;
import ua.tqs.joyride.entity.operator.VehicleType;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.DuplicateResourceException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.operator.HubService;
import ua.tqs.joyride.service.operator.VehicleRegistrationService;

/**
 * Registering and editing vehicles (SCRUM-52): a new vehicle starts INACTIVE in the operator's company (AC1), its
 * code is unique on the platform ignoring case (AC3), its hub has room for it (AC6, BR4), and edits follow AC7 to
 * AC13. BR3: an operator only uses their own company's hubs and vehicles. Field validation (AC2, AC4, AC5) is on
 * the request DTOs and is tested through the API (VehicleRegistrationControllerIT).
 */
@ExtendWith(MockitoExtension.class)
class VehicleRegistrationServiceTest {

    static final String RESERVED_OR_IN_USE_MESSAGE =
            "The vehicle is reserved or in use, so its hub, energy type and licence category can't be changed.";
    static final String RETIRED_MESSAGE = "A retired vehicle can't be edited.";
    static final String SEATS_MESSAGE =
            "The vehicle is assigned to a scheduled trip with a capacity of 20, so it needs at least 20 seats.";
    static final String LICENCE_MESSAGE =
            "The driver assigned to a scheduled trip with this vehicle doesn't have a BOAT licence.";

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant TELEMETRY_AT = Instant.parse("2026-06-01T10:15:30Z");

    @Mock
    private VehicleRepository vehicles;

    @Mock
    private HubRepository hubs;

    @Mock
    private VehicleTypeRepository types;

    @Mock
    private VehicleStatusRepository statuses;

    @Mock
    private TripRepository trips;

    @Mock
    private HubService hubService;

    @Mock
    private CurrentUserProvider currentUser;

    private VehicleRegistrationService service;

    private Company myCompany;
    private Company otherCompany;
    private Hub myHub;
    private Hub myOtherHub;
    private Hub theirHub;
    private final Map<VehicleState, VehicleStatus> seededStatuses = new EnumMap<>(VehicleState.class);
    private final Map<VehicleCategory, VehicleType> seededTypes = new EnumMap<>(VehicleCategory.class);

    @BeforeEach
    void setUp() {
        service = new VehicleRegistrationService(vehicles, hubs, types, statuses, trips, hubService, currentUser);
        myCompany = company();
        otherCompany = company();
        myHub = hubOf(myCompany);
        myOtherHub = hubOf(myCompany);
        theirHub = hubOf(otherCompany);
        for (VehicleState state : VehicleState.values()) {
            VehicleStatus status = new VehicleStatus();
            ReflectionTestUtils.setField(status, "id", UUID.randomUUID());
            status.setStatus(state);
            seededStatuses.put(state, status);
            lenient().when(statuses.findByStatus(state)).thenReturn(Optional.of(status));
        }
        for (VehicleCategory category : VehicleCategory.values()) {
            VehicleType type = new VehicleType();
            ReflectionTestUtils.setField(type, "id", UUID.randomUUID());
            type.setType(category);
            seededTypes.put(category, type);
            lenient().when(types.findByType(category)).thenReturn(Optional.of(type));
        }
        lenient().when(vehicles.save(any(Vehicle.class))).thenAnswer(invocation -> {
            Vehicle vehicle = invocation.getArgument(0);
            if (vehicle.getId() == null) {
                ReflectionTestUtils.setField(vehicle, "id", UUID.randomUUID());
            }
            return vehicle;
        });
    }

    @Nested
    class Register {

        @Test
        void createsAnInactiveVehicleInTheOperatorsCompany() { // AC1
            loggedInAsOperatorOf(myCompany);

            VehicleResponse created = service.register(request("BUS-01", myHub));

            ArgumentCaptor<Vehicle> saved = ArgumentCaptor.forClass(Vehicle.class);
            verify(vehicles).save(saved.capture());
            Vehicle vehicle = saved.getValue();
            assertThat(vehicle.getCompany()).isEqualTo(myCompany);
            assertThat(vehicle.getHub()).isEqualTo(myHub);
            assertThat(vehicle.getCode()).isEqualTo("BUS-01");
            assertThat(vehicle.getType().getType()).isEqualTo(VehicleCategory.TOURIST_TRAIN);
            assertThat(vehicle.getEnergyType()).isEqualTo(EnergyType.DIESEL);
            assertThat(vehicle.getLicenceCategory()).isEqualTo(LicenceCategory.D);
            assertThat(vehicle.getSeatCapacity()).isEqualTo(30);
            assertThat(vehicle.getDescription()).isEqualTo("Red city train");
            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.INACTIVE);

            assertThat(created.id()).isEqualTo(vehicle.getId());
            assertThat(created.state()).isEqualTo(VehicleState.INACTIVE);
            assertThat(created.hubId()).isEqualTo(myHub.getId());
            assertThat(created.type()).isEqualTo(VehicleCategory.TOURIST_TRAIN);
            assertThat(created.energyType()).isEqualTo(EnergyType.DIESEL);
            assertThat(created.licenceCategory()).isEqualTo(LicenceCategory.D);
            assertThat(created.seatCapacity()).isEqualTo(30);
            assertThat(created.description()).isEqualTo("Red city train");
        }

        @Test
        void checksTheHubHasRoomBeforeSaving() { // AC6, BR4
            loggedInAsOperatorOf(myCompany);

            service.register(request("BUS-01", myHub));

            verify(hubService).ensureRoomForAnotherVehicle(myHub);
        }

        @Test
        void refusesAVehicleWhenTheHubIsFull() { // AC6, BR4
            loggedInAsOperatorOf(myCompany);
            doThrow(new BusinessRuleException("The hub is full.")).when(hubService).ensureRoomForAnotherVehicle(myHub);

            assertThatThrownBy(() -> service.register(request("BUS-11", myHub)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage("The hub is full.");
            verify(vehicles, never()).save(any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"BUS-01", "bus-01"})
        void refusesACodeAlreadyInUseOnThePlatformIgnoringCase(String code) { // AC3
            loggedInAsOperatorOf(myCompany);
            when(vehicles.existsByCodeIgnoreCase(code)).thenReturn(true);

            assertThatThrownBy(() -> service.register(request(code, myHub)))
                    .isInstanceOf(DuplicateResourceException.class)
                    .hasMessage("The code " + code + " is already in use.");
            verify(vehicles, never()).save(any());
        }

        @Test
        void refusesAHubOfAnotherCompany() { // AC11, BR3
            loggedInAsOperatorOf(myCompany);

            assertThatThrownBy(() -> service.register(request("BUS-01", theirHub)))
                    .isInstanceOf(ForbiddenException.class);
            verify(vehicles, never()).save(any());
            verify(hubService, never()).ensureRoomForAnotherVehicle(any());
        }

        @Test
        void refusesAHubThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            Hub missing = new Hub();
            ReflectionTestUtils.setField(missing, "id", UUID.randomUUID());

            assertThatThrownBy(() -> service.register(request("BUS-01", missing)))
                    .isInstanceOf(ResourceNotFoundException.class);
            verify(vehicles, never()).save(any());
        }

        @Test
        void refusesUsersWithoutACompany() { // AC12: tourists and admins
            when(currentUser.currentUser())
                    .thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.register(request("BUS-01", myHub)))
                    .isInstanceOf(ForbiddenException.class);
            verify(vehicles, never()).save(any());
        }
    }

    @Nested
    class Edit {

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"AVAILABLE", "INACTIVE", "UNDER_MAINTENANCE"})
        void changesEveryEditableField(VehicleState state) { // AC7
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, state);

            VehicleResponse changed = service.update(vehicle.getId(), new VehicleUpdateRequest(EnergyType.ELECTRIC,
                    LicenceCategory.B, 2, myOtherHub.getId(), "Two-seat kart"));

            assertThat(vehicle.getEnergyType()).isEqualTo(EnergyType.ELECTRIC);
            assertThat(vehicle.getLicenceCategory()).isEqualTo(LicenceCategory.B);
            assertThat(vehicle.getSeatCapacity()).isEqualTo(2);
            assertThat(vehicle.getHub()).isEqualTo(myOtherHub);
            assertThat(vehicle.getDescription()).isEqualTo("Two-seat kart");
            assertThat(vehicle.getCode()).isEqualTo("BUS-01");
            assertThat(changed.hubId()).isEqualTo(myOtherHub.getId());
            assertThat(changed.state()).isEqualTo(state);
        }

        @Test
        void checksTheNewHubHasRoomWhenTheVehicleMoves() { // AC6, BR4
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, VehicleState.AVAILABLE);
            doThrow(new BusinessRuleException("The hub is full.")).when(hubService)
                    .ensureRoomForAnotherVehicle(myOtherHub);

            assertThatThrownBy(() -> service.update(vehicle.getId(), unchanged(vehicle, r -> withHub(r, myOtherHub))))
                    .isInstanceOf(BusinessRuleException.class);
            assertThat(vehicle.getHub()).isEqualTo(myHub);
        }

        @Test
        void doesNotCountTheVehicleAgainWhenItStaysInItsHub() { // BR4: a full hub still lets its vehicles be edited
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, VehicleState.AVAILABLE);

            service.update(vehicle.getId(), unchanged(vehicle, r -> withDescription(r, "New description")));

            verify(hubService, never()).ensureRoomForAnotherVehicle(any());
            assertThat(vehicle.getDescription()).isEqualTo("New description");
        }

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"RESERVED", "IN_USE"})
        void refusesAnotherHubWhileReservedOrInUse(VehicleState state) { // AC8
            assertRefusedWhileReservedOrInUse(state, r -> withHub(r, myOtherHub));
        }

        /** A vehicle's type is set when it is registered and never changes: the edit request has no type. */
        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"AVAILABLE", "INACTIVE", "UNDER_MAINTENANCE"})
        void keepsTheTypeOnEveryEdit(VehicleState state) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, state);

            VehicleResponse changed = service.update(vehicle.getId(), new VehicleUpdateRequest(EnergyType.ELECTRIC,
                    LicenceCategory.B, 2, myOtherHub.getId(), "Two-seat kart"));

            assertThat(vehicle.getType().getType()).isEqualTo(VehicleCategory.TOURIST_TRAIN);
            assertThat(changed.type()).isEqualTo(VehicleCategory.TOURIST_TRAIN);
            verify(types, never()).findByType(any());
        }

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"RESERVED", "IN_USE"})
        void refusesAnotherEnergyTypeWhileReservedOrInUse(VehicleState state) { // AC8
            assertRefusedWhileReservedOrInUse(state, r -> new VehicleUpdateRequest(EnergyType.HYBRID,
                    r.licenceCategory(), r.seatCapacity(), r.hubId(), r.description()));
        }

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"RESERVED", "IN_USE"})
        void refusesAnotherLicenceCategoryWhileReservedOrInUse(VehicleState state) { // AC8
            assertRefusedWhileReservedOrInUse(state, r -> withLicence(r, LicenceCategory.BOAT));
        }

        /** AC8 names only the hub, energy type and licence category; the description stays editable. */
        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"RESERVED", "IN_USE"})
        void changesTheDescriptionWhileReservedOrInUse(VehicleState state) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, state);

            service.update(vehicle.getId(), unchanged(vehicle, r -> withDescription(r, "New description")));

            assertThat(vehicle.getDescription()).isEqualTo("New description");
        }

        @Test
        void refusesAnyChangeToARetiredVehicle() { // agreed with the product owner: a retired vehicle is final
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, VehicleState.RETIRED);

            assertThatThrownBy(() -> service.update(vehicle.getId(),
                    unchanged(vehicle, r -> withDescription(r, "New description"))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage(RETIRED_MESSAGE);
            assertThat(vehicle.getDescription()).isEqualTo("Synthetic vehicle");
        }

        @Test
        void refusesFewerSeatsThanAScheduledTripsCapacity() { // AC9
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, VehicleState.AVAILABLE);
            scheduledTrips(vehicle, trip(20, null));

            assertThatThrownBy(() -> service.update(vehicle.getId(), unchanged(vehicle, r -> withSeats(r, 19))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage(SEATS_MESSAGE);
            assertThat(vehicle.getSeatCapacity()).isEqualTo(30);
        }

        @Test
        void acceptsAsManySeatsAsTheLargestScheduledTrip() { // AC9
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, VehicleState.AVAILABLE);
            scheduledTrips(vehicle, trip(12, null), trip(20, null));

            service.update(vehicle.getId(), unchanged(vehicle, r -> withSeats(r, 20)));

            assertThat(vehicle.getSeatCapacity()).isEqualTo(20);
        }

        @Test
        void refusesALicenceCategoryTheAssignedDriverDoesNotHave() { // AC13
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, VehicleState.AVAILABLE);
            scheduledTrips(vehicle, trip(20, driverWith("D")));

            assertThatThrownBy(() -> service.update(vehicle.getId(),
                    unchanged(vehicle, r -> withLicence(r, LicenceCategory.BOAT))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage(LICENCE_MESSAGE);
            assertThat(vehicle.getLicenceCategory()).isEqualTo(LicenceCategory.D);
        }

        @Test
        void acceptsALicenceCategoryEveryAssignedDriverHas() { // AC13
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, VehicleState.AVAILABLE);
            scheduledTrips(vehicle, trip(20, driverWith("BOAT")), trip(20, null));

            service.update(vehicle.getId(), unchanged(vehicle, r -> withLicence(r, LicenceCategory.BOAT)));

            assertThat(vehicle.getLicenceCategory()).isEqualTo(LicenceCategory.BOAT);
        }

        @Test
        void acceptsALicenceCategoryThatIsOneOfTheDriversSeveral() { // AC13, with SCRUM-56
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, VehicleState.AVAILABLE);
            scheduledTrips(vehicle, trip(20, driverWith("A", "B", "D")));

            service.update(vehicle.getId(), unchanged(vehicle, r -> withLicence(r, LicenceCategory.B)));

            assertThat(vehicle.getLicenceCategory()).isEqualTo(LicenceCategory.B);
        }

        @Test
        void neverChangesTheStateOrTheTelemetry() { // AC10
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, VehicleState.INACTIVE);

            service.update(vehicle.getId(), unchanged(vehicle, r -> withDescription(r, "New description")));

            assertThat(vehicle.getStatus().getStatus()).isEqualTo(VehicleState.INACTIVE);
            assertThat(vehicle.getEnergyLevel()).isEqualByComparingTo("87.50");
            assertThat(vehicle.getLatitude()).isEqualByComparingTo("40.641200");
            assertThat(vehicle.getLongitude()).isEqualByComparingTo("-8.654100");
            assertThat(vehicle.getLastTelemetryAt()).isEqualTo(TELEMETRY_AT);
        }

        @Test
        void refusesAVehicleOfAnotherCompany() { // AC11, BR3
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(otherCompany, theirHub, VehicleState.AVAILABLE);

            assertThatThrownBy(() -> service.update(vehicle.getId(),
                    unchanged(vehicle, r -> withDescription(r, "New description"))))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(vehicle.getDescription()).isEqualTo("Synthetic vehicle");
        }

        @Test
        void refusesMovingAVehicleToAnotherCompanysHub() { // AC11, BR3
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, VehicleState.AVAILABLE);

            assertThatThrownBy(() -> service.update(vehicle.getId(), unchanged(vehicle, r -> withHub(r, theirHub))))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(vehicle.getHub()).isEqualTo(myHub);
        }

        @Test
        void refusesAVehicleThatDoesNotExist() {
            loggedInAsOperatorOf(myCompany);
            UUID missing = UUID.randomUUID();
            when(vehicles.findById(missing)).thenReturn(Optional.empty());

            VehicleUpdateRequest request = new VehicleUpdateRequest(EnergyType.ELECTRIC, LicenceCategory.B, 2,
                    myHub.getId(), "Two-seat kart");
            assertThatThrownBy(() -> service.update(missing, request))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        private void assertRefusedWhileReservedOrInUse(VehicleState state,
                UnaryOperator<VehicleUpdateRequest> change) {
            loggedInAsOperatorOf(myCompany);
            Vehicle vehicle = vehicleOf(myCompany, myHub, state);

            assertThatThrownBy(() -> service.update(vehicle.getId(), unchanged(vehicle, change)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessage(RESERVED_OR_IN_USE_MESSAGE);
            assertThat(vehicle.getHub()).isEqualTo(myHub);
            assertThat(vehicle.getType().getType()).isEqualTo(VehicleCategory.TOURIST_TRAIN);
            assertThat(vehicle.getEnergyType()).isEqualTo(EnergyType.DIESEL);
            assertThat(vehicle.getLicenceCategory()).isEqualTo(LicenceCategory.D);
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------------------------

    private void loggedInAsOperatorOf(Company company) {
        when(currentUser.currentUser())
                .thenReturn(new CurrentUser(USER_ID, company.getId(), Set.of(Role.OPERATOR)));
    }

    private static VehicleRequest request(String code, Hub hub) {
        return new VehicleRequest(code, VehicleCategory.TOURIST_TRAIN, EnergyType.DIESEL, LicenceCategory.D, 30,
                hub.getId(), "Red city train");
    }

    /** The vehicle's current values, with one change applied. */
    private static VehicleUpdateRequest unchanged(Vehicle vehicle, UnaryOperator<VehicleUpdateRequest> change) {
        return change.apply(new VehicleUpdateRequest(vehicle.getEnergyType(), vehicle.getLicenceCategory(),
                vehicle.getSeatCapacity(), vehicle.getHub().getId(), vehicle.getDescription()));
    }

    private static VehicleUpdateRequest withHub(VehicleUpdateRequest r, Hub hub) {
        return new VehicleUpdateRequest(r.energyType(), r.licenceCategory(), r.seatCapacity(), hub.getId(),
                r.description());
    }

    private static VehicleUpdateRequest withDescription(VehicleUpdateRequest r, String description) {
        return new VehicleUpdateRequest(r.energyType(), r.licenceCategory(), r.seatCapacity(), r.hubId(),
                description);
    }

    private static VehicleUpdateRequest withSeats(VehicleUpdateRequest r, int seats) {
        return new VehicleUpdateRequest(r.energyType(), r.licenceCategory(), seats, r.hubId(),
                r.description());
    }

    private static VehicleUpdateRequest withLicence(VehicleUpdateRequest r, LicenceCategory category) {
        return new VehicleUpdateRequest(r.energyType(), category, r.seatCapacity(), r.hubId(),
                r.description());
    }

    /** A hub the repository finds by id. */
    private Hub hubOf(Company company) {
        Hub hub = new Hub();
        ReflectionTestUtils.setField(hub, "id", UUID.randomUUID());
        hub.setName("Synthetic Hub");
        hub.setMaxVehicles(10);
        hub.setCompany(company);
        lenient().when(hubs.findById(hub.getId())).thenReturn(Optional.of(hub));
        return hub;
    }

    /** A 30-seat diesel tourist train needing a D licence, which the repository finds by id. */
    private Vehicle vehicleOf(Company company, Hub hub, VehicleState state) {
        Vehicle vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", UUID.randomUUID());
        vehicle.setCode("BUS-01");
        vehicle.setType(seededTypes.get(VehicleCategory.TOURIST_TRAIN));
        vehicle.setEnergyType(EnergyType.DIESEL);
        vehicle.setLicenceCategory(LicenceCategory.D);
        vehicle.setSeatCapacity(30);
        vehicle.setDescription("Synthetic vehicle");
        vehicle.setHub(hub);
        vehicle.setCompany(company);
        vehicle.setStatus(seededStatuses.get(state));
        vehicle.setEnergyLevel(new BigDecimal("87.50"));
        vehicle.setLatitude(new BigDecimal("40.641200"));
        vehicle.setLongitude(new BigDecimal("-8.654100"));
        vehicle.setLastTelemetryAt(TELEMETRY_AT);
        lenient().when(vehicles.findById(vehicle.getId())).thenReturn(Optional.of(vehicle));
        lenient().when(trips.findByVehicleIdAndStatusStatus(vehicle.getId(), TripState.SCHEDULED))
                .thenReturn(List.of());
        return vehicle;
    }

    /** Only the vehicle's scheduled trips count for AC9 and AC13. */
    private void scheduledTrips(Vehicle vehicle, Trip... scheduled) {
        when(trips.findByVehicleIdAndStatusStatus(vehicle.getId(), TripState.SCHEDULED))
                .thenReturn(List.of(scheduled));
    }

    private static Trip trip(int capacity, Driver driver) {
        Trip trip = new Trip();
        ReflectionTestUtils.setField(trip, "id", UUID.randomUUID());
        trip.setCapacity(capacity);
        trip.setDriver(driver);
        return trip;
    }

    /** A driver with these licence categories, e.g. "B", "D" (a driver may hold several, SCRUM-56). */
    private static Driver driverWith(String... licenceCategories) {
        Driver driver = new Driver();
        ReflectionTestUtils.setField(driver, "id", UUID.randomUUID());
        EnumSet<LicenceCategory> categories = EnumSet.noneOf(LicenceCategory.class);
        Arrays.stream(licenceCategories).map(LicenceCategory::valueOf).forEach(categories::add);
        driver.setLicenceCategories(categories);
        return driver;
    }

    private static Company company() {
        Company company = new Company();
        ReflectionTestUtils.setField(company, "id", UUID.randomUUID());
        company.setName("Synthetic Company");
        return company;
    }
}
