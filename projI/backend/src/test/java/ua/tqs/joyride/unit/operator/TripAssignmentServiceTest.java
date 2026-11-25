package ua.tqs.joyride.unit.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.dto.operator.CompanyTripResponse;
import ua.tqs.joyride.dto.operator.DriverResponse;
import ua.tqs.joyride.dto.operator.TripAssignmentRequest;
import ua.tqs.joyride.dto.operator.VehicleResponse;
import ua.tqs.joyride.entity.Trip;
import ua.tqs.joyride.entity.TripState;
import ua.tqs.joyride.entity.TripStatus;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.entity.operator.VehicleStatus;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.TripRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.operator.TripAssignmentService;
import ua.tqs.joyride.service.operator.VehicleReservations;
import ua.tqs.joyride.service.operator.RulesOfUse;

/**
 * Assigning a vehicle and a driver to a trip of the operator's company (SCRUM-56): the trip, vehicle and driver are
 * locked and must be the company's own (AC11, BR3); the trip must be SCHEDULED (AC10); the vehicle and driver must meet
 * the rules ({@code TripAssignmentRulesTest}) and have no overlapping trip (AC2, AC8). The vehicle becomes RESERVED and
 * a replaced one is released (AC1, AC9). One of the two can be assigned alone. The options list only what fits.
 * "Now" is 2026-12-01 09:00 UTC; the trip runs on 2026-12-02 from 16:00 to 17:30 UTC.
 */
@ExtendWith(MockitoExtension.class)
class TripAssignmentServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant START = Instant.parse("2026-12-02T16:00:00Z");
    private static final Instant END = Instant.parse("2026-12-02T17:30:00Z");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T09:00:00Z"),
            ZoneId.of("Europe/Lisbon"));

    @Mock
    private TripRepository trips;

    @Mock
    private VehicleRepository vehicles;

    @Mock
    private DriverRepository drivers;

    @Mock
    private VehicleReservations reservations;

    @Mock
    private CurrentUserProvider currentUser;

    private TripAssignmentService service;

    /**
     * The company's rules of use (SCRUM-70). The SCRUM-56 tests below were written for a minimum of 20% and no gap
     * between trips; {@link CompanyRules} sets other values.
     */
    private RulesOfUse rules = rules(new BigDecimal("20"), Duration.ZERO);

    private Company myCompany;
    private Company otherCompany;
    private Hub hub;
    private Trip trip;
    private Vehicle bus;
    private Driver ana;

    @BeforeEach
    void setUp() {
        service = new TripAssignmentService(trips, vehicles, drivers, reservations, currentUser, CLOCK,
                companyId -> rules);
        myCompany = withId(new Company());
        otherCompany = withId(new Company());
        hub = withId(new Hub());
        hub.setName("Aveiro Hub");
        hub.setCompany(myCompany);
        trip = trip(TripState.SCHEDULED);
        bus = vehicle(myCompany, "BUS-01", VehicleState.AVAILABLE);
        ana = driver(myCompany, "Ana", LocalDate.of(2030, 12, 31), LicenceCategory.B, LicenceCategory.D);
        lenient().when(trips.findByIdForUpdate(trip.getId())).thenReturn(Optional.of(trip));
        lenient().when(vehicles.findByIdForUpdate(bus.getId())).thenReturn(Optional.of(bus));
        lenient().when(drivers.findByIdForUpdate(ana.getId())).thenReturn(Optional.of(ana));
        lenient().when(currentUser.currentUser())
                .thenReturn(new CurrentUser(USER_ID, myCompany.getId(), Set.of(Role.OPERATOR)));
    }

    /** AC1: both are linked, the vehicle becomes RESERVED and the trip is now visible to tourists. */
    @Nested
    class Assign {

        @Test
        void linksTheVehicleAndTheDriverAndReservesTheVehicle() {
            CompanyTripResponse assigned = service.assign(trip.getId(), both(bus, ana));

            assertThat(trip.getVehicle()).isSameAs(bus);
            assertThat(trip.getDriver()).isSameAs(ana);
            verify(reservations).reserve(bus);
            assertThat(assigned.vehicleId()).isEqualTo(bus.getId());
            assertThat(assigned.vehicleCode()).isEqualTo("BUS-01");
            assertThat(assigned.driverId()).isEqualTo(ana.getId());
            assertThat(assigned.driverName()).isEqualTo("Ana Sample");
            assertThat(assigned.visibleToTourists()).isTrue();
        }

        @Test
        void checksTheOverlapsOfTheVehicleAndTheDriverOverTheTripsSchedule() { // AC2, AC8
            service.assign(trip.getId(), both(bus, ana));

            verify(trips).findClashesOfVehicle(bus.getId(), trip.getId(), START, END);
            verify(trips).findClashesOfDriver(ana.getId(), trip.getId(), START, END);
        }

        @Test
        void aReservedVehicleWithoutAnOverlappingTripCanTakeTheTrip() { // AC2, as agreed with the PO
            bus.getStatus().setStatus(VehicleState.RESERVED);

            service.assign(trip.getId(), both(bus, ana));

            assertThat(trip.getVehicle()).isSameAs(bus);
        }

        @Test
        void assignsOnlyAVehicle() { // as agreed with the PO: one at a time
            CompanyTripResponse assigned = service.assign(trip.getId(), new TripAssignmentRequest(bus.getId(), null));

            assertThat(trip.getVehicle()).isSameAs(bus);
            assertThat(trip.getDriver()).isNull();
            verify(reservations).reserve(bus);
            assertThat(assigned.visibleToTourists()).isFalse();
        }

        @Test
        void assignsOnlyADriver() { // as agreed with the PO: one at a time
            CompanyTripResponse assigned = service.assign(trip.getId(), new TripAssignmentRequest(null, ana.getId()));

            assertThat(trip.getDriver()).isSameAs(ana);
            assertThat(trip.getVehicle()).isNull();
            verify(reservations, never()).reserve(any());
            assertThat(assigned.visibleToTourists()).isFalse();
        }
    }

    /** AC2 to AC8: a vehicle or a driver that breaks a rule is refused, and nothing changes. */
    @Nested
    class Rules {

        @ParameterizedTest
        @EnumSource(value = VehicleState.class, names = {"IN_USE", "UNDER_MAINTENANCE", "INACTIVE", "RETIRED"})
        void refusesAVehicleThatIsNotAvailable(VehicleState state) { // AC2
            bus.getStatus().setStatus(state);

            assertRefused(both(bus, ana), "The vehicle is not available");
        }

        @Test
        void refusesAVehicleAlreadyOnAnOverlappingTrip() { // AC2
            Trip other = trip(TripState.SCHEDULED);
            other.setTitle("Evening canal");
            when(trips.findClashesOfVehicle(bus.getId(), trip.getId(), START, END)).thenReturn(List.of(other));

            assertRefused(both(bus, ana), "The vehicle is already assigned to an overlapping trip");
            assertThatThrownBy(() -> service.assign(trip.getId(), both(bus, ana)))
                    .hasMessageContaining("Evening canal");
        }

        @Test
        void refusesAVehicleWithTooLittleEnergy() { // AC3
            bus.setEnergyLevel(new BigDecimal("15"));

            assertRefused(both(bus, ana), "The vehicle's energy level is too low");
        }

        @Test
        void refusesAVehicleWithTooFewSeats() { // AC4
            bus.setSeatCapacity(6);

            assertRefused(both(bus, ana), "The vehicle does not have enough seats");
        }

        @Test
        void refusesAVehicleAtAnotherHub() { // AC5
            Hub other = withId(new Hub());
            other.setCompany(myCompany);
            bus.setHub(other);

            assertRefused(both(bus, ana), "The vehicle is not at the trip's departure hub");
        }

        @Test
        void refusesADriverWithoutTheVehiclesLicence() { // AC6
            bus.setLicenceCategory(LicenceCategory.C);

            assertRefused(both(bus, ana), "The driver's licence does not allow driving this vehicle");
        }

        @Test
        void refusesADriverWhoCannotDriveTheVehicleAlreadyOnTheTrip() { // AC6, driver alone
            Vehicle truck = vehicle(myCompany, "TRK-01", VehicleState.RESERVED);
            truck.setLicenceCategory(LicenceCategory.C);
            trip.setVehicle(truck);

            assertRefused(new TripAssignmentRequest(null, ana.getId()),
                    "The driver's licence does not allow driving this vehicle");
            assertThat(trip.getDriver()).isNull();
        }

        @Test
        void refusesAVehicleThatTheDriverAlreadyOnTheTripCannotDrive() { // AC6, vehicle alone
            trip.setDriver(driver(myCompany, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.B));

            assertRefused(new TripAssignmentRequest(bus.getId(), null),
                    "The driver's licence does not allow driving this vehicle");
            assertThat(trip.getVehicle()).isNull();
        }

        @Test
        void refusesADriverWhoseLicenceExpiresBeforeTheTripEnds() { // AC7
            ana.setLicenceExpiry(LocalDate.of(2026, 12, 1));

            assertRefused(both(bus, ana), "The driver's licence is not valid for the trip date");
        }

        @Test
        void refusesADriverAlreadyOnAnOverlappingTrip() { // AC8
            Trip other = trip(TripState.IN_PROGRESS);
            other.setTitle("Evening canal");
            when(trips.findClashesOfDriver(ana.getId(), trip.getId(), START, END)).thenReturn(List.of(other));

            assertRefused(both(bus, ana), "The driver is already assigned to an overlapping trip");
        }

        private void assertRefused(TripAssignmentRequest request, String reason) {
            Vehicle vehicleBefore = trip.getVehicle();
            Driver driverBefore = trip.getDriver();

            assertThatThrownBy(() -> service.assign(trip.getId(), request))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageStartingWith(reason);

            assertThat(trip.getVehicle()).isSameAs(vehicleBefore);
            assertThat(trip.getDriver()).isSameAs(driverBefore);
            verify(reservations, never()).reserve(any());
            verify(reservations, never()).release(any(), any());
        }
    }

    /** AC9: while the trip is SCHEDULED, the vehicle, the driver or both can be replaced. */
    @Nested
    class Replace {

        private Vehicle previous;

        @BeforeEach
        void assignedBefore() {
            previous = vehicle(myCompany, "BUS-00", VehicleState.RESERVED);
            trip.setVehicle(previous);
            trip.setDriver(driver(myCompany, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.D));
        }

        @Test
        void releasesTheReplacedVehicleAndReservesTheNewOne() {
            service.assign(trip.getId(), new TripAssignmentRequest(bus.getId(), null));

            assertThat(trip.getVehicle()).isSameAs(bus);
            verify(reservations).release(previous, trip.getId());
            verify(reservations).reserve(bus);
        }

        @Test
        void replacingOnlyTheDriverKeepsTheVehicle() {
            service.assign(trip.getId(), new TripAssignmentRequest(null, ana.getId()));

            assertThat(trip.getDriver()).isSameAs(ana);
            assertThat(trip.getVehicle()).isSameAs(previous);
            verify(reservations, never()).release(any(), any());
        }

        @Test
        void sendingTheSameVehicleAgainDoesNotReleaseIt() {
            when(vehicles.findByIdForUpdate(previous.getId())).thenReturn(Optional.of(previous));

            service.assign(trip.getId(), new TripAssignmentRequest(previous.getId(), ana.getId()));

            assertThat(trip.getVehicle()).isSameAs(previous);
            verify(reservations, never()).release(any(), any());
        }
    }

    /** AC10, AC11: only scheduled trips, and only the company's own trips, vehicles and drivers. */
    @Nested
    class Access {

        @ParameterizedTest
        @EnumSource(value = TripState.class, names = {"IN_PROGRESS", "COMPLETED", "CANCELLED"})
        void refusesATripThatIsNotScheduled(TripState state) { // AC10
            trip.getStatus().setStatus(state);

            assertThatThrownBy(() -> service.assign(trip.getId(), both(bus, ana)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageStartingWith("Only scheduled trips can be assigned");
            assertThat(trip.getVehicle()).isNull();
            assertThat(trip.getDriver()).isNull();
            verify(reservations, never()).reserve(any());
        }

        @Test
        void refusesAnotherCompanysTrip() { // AC11
            trip.setCompany(otherCompany);

            assertThatThrownBy(() -> service.assign(trip.getId(), both(bus, ana)))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(trip.getVehicle()).isNull();
        }

        @Test
        void refusesAnotherCompanysVehicle() { // AC11
            bus.setCompany(otherCompany);

            assertThatThrownBy(() -> service.assign(trip.getId(), both(bus, ana)))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(trip.getVehicle()).isNull();
            verify(reservations, never()).reserve(any());
        }

        @Test
        void refusesAnotherCompanysDriver() { // AC11
            ana.setCompany(otherCompany);

            assertThatThrownBy(() -> service.assign(trip.getId(), both(bus, ana)))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(trip.getDriver()).isNull();
            assertThat(trip.getVehicle()).isNull();
        }

        @Test
        void aTripVehicleOrDriverThatDoesNotExistIsNotFound() {
            UUID unknown = UUID.randomUUID();
            when(trips.findByIdForUpdate(unknown)).thenReturn(Optional.empty());
            when(vehicles.findByIdForUpdate(unknown)).thenReturn(Optional.empty());
            when(drivers.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.assign(unknown, both(bus, ana)))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> service.assign(trip.getId(), new TripAssignmentRequest(unknown, null)))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> service.assign(trip.getId(), new TripAssignmentRequest(null, unknown)))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void onlyOperatorsAssign() {
            when(currentUser.currentUser()).thenReturn(new CurrentUser(USER_ID, null, Set.of(Role.TOURIST)));

            assertThatThrownBy(() -> service.assign(trip.getId(), both(bus, ana)))
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    /** AC11, and agreed with the PO: the options are the company's vehicles and drivers that fit the trip. */
    @Nested
    class Options {

        @BeforeEach
        void readOnly() {
            lenient().when(trips.findById(trip.getId())).thenReturn(Optional.of(trip));
            lenient().when(vehicles.findById(bus.getId())).thenReturn(Optional.of(bus));
            lenient().when(drivers.findById(ana.getId())).thenReturn(Optional.of(ana));
        }

        @Test
        void offersOnlyTheVehiclesAtTheDepartureHubThatFit() {
            Vehicle lowEnergy = vehicle(myCompany, "LOW-01", VehicleState.AVAILABLE);
            lowEnergy.setEnergyLevel(new BigDecimal("15"));
            Vehicle inMaintenance = vehicle(myCompany, "MNT-01", VehicleState.UNDER_MAINTENANCE);
            Vehicle busy = vehicle(myCompany, "BSY-01", VehicleState.RESERVED);
            // lenient: the other candidates are checked too, with their own ids
            lenient().when(trips.findClashesOfVehicle(eq(busy.getId()), eq(trip.getId()), any(), any()))
                    .thenReturn(List.of(trip(TripState.SCHEDULED)));
            when(vehicles.findByHubIdOrderByCodeAsc(hub.getId()))
                    .thenReturn(List.of(bus, busy, lowEnergy, inMaintenance));

            List<VehicleResponse> offered = service.assignableVehicles(trip.getId(), null);

            assertThat(offered).extracting(VehicleResponse::code).containsExactly("BUS-01");
        }

        @Test
        void offersOnlyVehiclesTheChosenDriverCanDrive() { // AC6
            Vehicle truck = vehicle(myCompany, "TRK-01", VehicleState.AVAILABLE);
            truck.setLicenceCategory(LicenceCategory.C);
            when(vehicles.findByHubIdOrderByCodeAsc(hub.getId())).thenReturn(List.of(bus, truck));

            assertThat(service.assignableVehicles(trip.getId(), ana.getId()))
                    .extracting(VehicleResponse::code).containsExactly("BUS-01");
        }

        @Test
        void withoutAChosenDriverTheTripsDriverMustBeAbleToDriveTheVehicle() { // AC6
            trip.setDriver(driver(myCompany, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.C));
            Vehicle truck = vehicle(myCompany, "TRK-01", VehicleState.AVAILABLE);
            truck.setLicenceCategory(LicenceCategory.C);
            when(vehicles.findByHubIdOrderByCodeAsc(hub.getId())).thenReturn(List.of(bus, truck));

            assertThat(service.assignableVehicles(trip.getId(), null))
                    .extracting(VehicleResponse::code).containsExactly("TRK-01");
        }

        @Test
        void offersOnlyTheDriversThatFit() {
            Driver expired = driver(myCompany, "Old", LocalDate.of(2026, 12, 1), LicenceCategory.D);
            Driver busy = driver(myCompany, "Busy", LocalDate.of(2030, 12, 31), LicenceCategory.D);
            // lenient: the other candidates are checked too, with their own ids
            lenient().when(trips.findClashesOfDriver(eq(busy.getId()), eq(trip.getId()), any(), any()))
                    .thenReturn(List.of(trip(TripState.SCHEDULED)));
            when(drivers.findByCompanyIdOrderByLnameAscFnameAsc(myCompany.getId()))
                    .thenReturn(List.of(ana, busy, expired));

            List<DriverResponse> offered = service.assignableDrivers(trip.getId(), null);

            assertThat(offered).extracting(DriverResponse::firstName).containsExactly("Ana");
        }

        @Test
        void offersOnlyDriversWhoCanDriveTheChosenVehicle() { // AC6
            Driver carOnly = driver(myCompany, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.B);
            when(drivers.findByCompanyIdOrderByLnameAscFnameAsc(myCompany.getId())).thenReturn(List.of(ana, carOnly));

            assertThat(service.assignableDrivers(trip.getId(), bus.getId()))
                    .extracting(DriverResponse::firstName).containsExactly("Ana");
        }

        @Test
        void withoutAChosenVehicleTheDriversMustBeAbleToDriveTheTripsVehicle() { // AC6
            trip.setVehicle(bus);
            Driver carOnly = driver(myCompany, "Rui", LocalDate.of(2030, 12, 31), LicenceCategory.B);
            when(drivers.findByCompanyIdOrderByLnameAscFnameAsc(myCompany.getId())).thenReturn(List.of(ana, carOnly));

            assertThat(service.assignableDrivers(trip.getId(), null))
                    .extracting(DriverResponse::firstName).containsExactly("Ana");
        }

        @Test
        void theOptionsOfAnotherCompanysTripAreDenied() { // AC11
            trip.setCompany(otherCompany);

            assertThatThrownBy(() -> service.assignableVehicles(trip.getId(), null))
                    .isInstanceOf(ForbiddenException.class);
            assertThatThrownBy(() -> service.assignableDrivers(trip.getId(), null))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void anotherCompanysVehicleOrDriverCannotBeChosen() { // AC11
            bus.setCompany(otherCompany);
            ana.setCompany(otherCompany);

            assertThatThrownBy(() -> service.assignableVehicles(trip.getId(), ana.getId()))
                    .isInstanceOf(ForbiddenException.class);
            assertThatThrownBy(() -> service.assignableDrivers(trip.getId(), bus.getId()))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test
        void aTripThatIsNotScheduledHasNoOptions() { // AC10
            trip.getStatus().setStatus(TripState.COMPLETED);

            assertThatThrownBy(() -> service.assignableVehicles(trip.getId(), null))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageStartingWith("Only scheduled trips can be assigned");
            assertThatThrownBy(() -> service.assignableDrivers(trip.getId(), null))
                    .isInstanceOf(BusinessRuleException.class);
        }
    }

    /** SCRUM-70: the company's minimum energy level (BR7) and turnaround gap (BR8). */
    @Nested
    class CompanyRules {

        @Test
        void refusesAnElectricVehicleBelowTheCompanysMinimum() { // BR7
            rules = rules(new BigDecimal("30"), Duration.ZERO);
            bus.setEnergyLevel(new BigDecimal("25"));

            assertRefused(both(bus, ana), "The vehicle's energy level is too low");
        }

        @Test
        void looksForClashesWithinTheGapAroundTheTrip() { // BR8
            rules = rules(new BigDecimal("20"), Duration.ofMinutes(15));

            service.assign(trip.getId(), both(bus, ana));

            verify(trips).findClashesOfVehicle(bus.getId(), trip.getId(), START.minus(Duration.ofMinutes(15)),
                    END.plus(Duration.ofMinutes(15)));
            verify(trips).findClashesOfDriver(ana.getId(), trip.getId(), START.minus(Duration.ofMinutes(15)),
                    END.plus(Duration.ofMinutes(15)));
        }

        @Test
        void saysTheGapIsMissingWhenTheOtherTripDoesNotOverlap() { // BR8
            rules = rules(new BigDecimal("20"), Duration.ofMinutes(15));
            Trip before = trip(TripState.SCHEDULED);
            before.setTitle("Morning canal");
            before.setScheduledStart(START.minus(Duration.ofMinutes(70)));
            before.setScheduledEnd(START.minus(Duration.ofMinutes(10)));
            when(trips.findClashesOfVehicle(eq(bus.getId()), eq(trip.getId()), any(), any()))
                    .thenReturn(List.of(before));

            assertRefused(both(bus, ana), "The vehicle needs 15 min between trips");
            assertThatThrownBy(() -> service.assign(trip.getId(), both(bus, ana)))
                    .hasMessageContaining("Morning canal");
        }

        @Test
        void saysTheDriverNeedsTheGapToo() { // BR8
            rules = rules(new BigDecimal("20"), Duration.ofMinutes(20));
            Trip after = trip(TripState.SCHEDULED);
            after.setScheduledStart(END.plus(Duration.ofMinutes(5)));
            after.setScheduledEnd(END.plus(Duration.ofMinutes(65)));
            when(trips.findClashesOfDriver(eq(ana.getId()), eq(trip.getId()), any(), any()))
                    .thenReturn(List.of(after));

            assertRefused(both(bus, ana), "The driver needs 20 min between trips");
        }

        private void assertRefused(TripAssignmentRequest request, String reason) {
            assertThatThrownBy(() -> service.assign(trip.getId(), request))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageStartingWith(reason);
            assertThat(trip.getVehicle()).isNull();
            assertThat(trip.getDriver()).isNull();
        }
    }

    private static RulesOfUse rules(BigDecimal minEnergyLevel, Duration gap) {
        RulesOfUse defaults = RulesOfUse.defaults();
        return new RulesOfUse(defaults.minTripDuration(), defaults.maxTripDuration(), defaults.bookingCutoff(),
                defaults.paymentHold(), minEnergyLevel, gap);
    }

    // ---------------------------------------------------------------------------------------------------------------

    private static TripAssignmentRequest both(Vehicle vehicle, Driver driver) {
        return new TripAssignmentRequest(vehicle.getId(), driver.getId());
    }

    private Trip trip(TripState state) {
        TripStatus status = new TripStatus();
        status.setStatus(state);
        Trip created = withId(new Trip());
        created.setTitle("Ria at sunset");
        created.setRoute("{\"stops\": [{\"name\": \"Canal Central\", \"lat\": 40.6411, \"lon\": -8.6536}, "
                + "{\"name\": \"Costa Nova\", \"lat\": 40.6119, \"lon\": -8.7517}]}");
        created.setCompany(myCompany);
        created.setHub(hub);
        created.setScheduledStart(START);
        created.setScheduledEnd(END);
        created.setCapacity(20);
        created.setPrice(new BigDecimal("15.00"));
        created.setStatus(status);
        return created;
    }

    private Vehicle vehicle(Company company, String code, VehicleState state) {
        VehicleStatus status = new VehicleStatus();
        status.setStatus(state);
        Vehicle vehicle = withId(new Vehicle());
        vehicle.setCode(code);
        vehicle.setCompany(company);
        vehicle.setHub(hub);
        vehicle.setStatus(status);
        vehicle.setEnergyLevel(new BigDecimal("80"));
        vehicle.setSeatCapacity(20);
        vehicle.setLicenceCategory(LicenceCategory.D);
        return vehicle;
    }

    private static Driver driver(Company company, String firstName, LocalDate expiry, LicenceCategory first,
            LicenceCategory... others) {
        Driver driver = withId(new Driver());
        driver.setFname(firstName);
        driver.setLname("Sample");
        driver.setLicenceNumber("AV-" + UUID.randomUUID().toString().substring(0, 6));
        driver.setLicenceCategories(EnumSet.of(first, others));
        driver.setLicenceExpiry(expiry);
        driver.setCompany(company);
        return driver;
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
