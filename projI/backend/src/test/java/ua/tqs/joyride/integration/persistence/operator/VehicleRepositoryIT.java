package ua.tqs.joyride.integration.persistence.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.ServiceOffering;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleCategory;
import ua.tqs.joyride.entity.operator.VehicleHistory;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketStatusRepository;
import ua.tqs.joyride.repository.operator.ServiceOfferingRepository;
import ua.tqs.joyride.repository.operator.VehicleHistoryRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleTypeRepository;

/**
 * The fleet: services, hubs, vehicles, their telemetry history and maintenance tickets.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class VehicleRepositoryIT {

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private VehicleTypeRepository vehicleTypes;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    @Autowired
    private VehicleHistoryRepository history;

    @Autowired
    private HubRepository hubs;

    @Autowired
    private ServiceOfferingRepository services;

    @Autowired
    private MaintenanceTicketRepository tickets;

    @Autowired
    private MaintenanceTicketStatusRepository ticketStatuses;

    @Autowired
    private TestEntityManager em;

    @Test
    void savesAndLoadsAServiceAndItsHub() {
        Company company = em.persist(TestData.company());
        ServiceOffering service = services.save(TestData.service(company));
        Hub hub = hubs.saveAndFlush(TestData.hub(company, service));
        em.clear();

        Hub loaded = hubs.findById(hub.getId()).orElseThrow();

        assertThat(loaded.getName()).isEqualTo("Test Hub");
        assertThat(loaded.getAddress()).isEqualTo("1 Test Street");
        assertThat(loaded.getLatitude()).isEqualByComparingTo("40.640600");
        assertThat(loaded.getLongitude()).isEqualByComparingTo("-8.653800");
        assertThat(loaded.getMaxVehicles()).isEqualTo(10);
        assertThat(loaded.getOpeningHours()).isEqualTo(LocalTime.of(9, 0));
        assertThat(loaded.getClosingHours()).isEqualTo(LocalTime.of(19, 0));
        assertThat(loaded.getCompany().getId()).isEqualTo(company.getId());
        assertThat(loaded.getService().getServiceType()).isEqualTo("Guided tour");
        assertThat(loaded.getService().getDescription()).isEqualTo("Synthetic service for tests");
        assertThat(loaded.getService().getCompany().getId()).isEqualTo(company.getId());
    }

    @Test
    void savesAHubWhoseOpeningHoursCrossMidnight() {
        Company company = em.persist(TestData.company());
        Hub hub = TestData.hub(company, null);
        hub.setOpeningHours(LocalTime.of(19, 0));
        hub.setClosingHours(LocalTime.of(2, 0));
        hubs.saveAndFlush(hub);
        em.clear();

        Hub loaded = hubs.findById(hub.getId()).orElseThrow();

        assertThat(loaded.getOpeningHours()).isEqualTo(LocalTime.of(19, 0));
        assertThat(loaded.getClosingHours()).isEqualTo(LocalTime.of(2, 0));
    }

    @Test
    void refusesAHubThatOpensAndClosesAtTheSameTime() {
        Company company = em.persist(TestData.company());
        Hub hub = TestData.hub(company, null);
        hub.setOpeningHours(LocalTime.of(9, 0));
        hub.setClosingHours(LocalTime.of(9, 0));

        assertThatThrownBy(() -> hubs.saveAndFlush(hub))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void savesAndLoadsAVehicleWithItsTypeAndStatus() {
        Company company = em.persist(TestData.company());
        Hub hub = em.persist(TestData.hub(company, em.persist(TestData.service(company))));
        Vehicle vehicle = TestData.vehicle(company, hub);
        vehicle.setType(vehicleTypes.findByType(VehicleCategory.TUKTUK).orElseThrow());
        vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.AVAILABLE).orElseThrow());
        vehicles.saveAndFlush(vehicle);
        em.clear();

        Vehicle loaded = vehicles.findById(vehicle.getId()).orElseThrow();

        assertThat(loaded.getCode()).isEqualTo("VH-0001");
        assertThat(loaded.getEnergyType()).isEqualTo(EnergyType.ELECTRIC);
        assertThat(loaded.getLicenceCategory()).isEqualTo(LicenceCategory.B);
        assertThat(loaded.getSeatCapacity()).isEqualTo(20);
        assertThat(loaded.getDescription()).isEqualTo("Synthetic vehicle for tests");
        assertThat(loaded.getLatitude()).isEqualByComparingTo("40.641200");
        assertThat(loaded.getLongitude()).isEqualByComparingTo("-8.654100");
        assertThat(loaded.getLastTelemetryAt()).isEqualTo(TestData.NOW);
        assertThat(loaded.getEnergyLevel()).isEqualByComparingTo("87.50");
        assertThat(loaded.getType().getType()).isEqualTo(VehicleCategory.TUKTUK);
        assertThat(loaded.getStatus().getStatus()).isEqualTo(VehicleState.AVAILABLE);
        assertThat(loaded.getHub().getId()).isEqualTo(hub.getId());
        assertThat(loaded.getCompany().getId()).isEqualTo(company.getId());
    }

    @Test
    void savesAndLoadsATelemetryReading() {
        Company company = em.persist(TestData.company());
        Vehicle vehicle = em.persist(TestData.vehicle(company, null));
        VehicleHistory reading = new VehicleHistory();
        reading.setVehicle(vehicle);
        reading.setLatitude(new BigDecimal("40.630000"));
        reading.setLongitude(new BigDecimal("-8.650000"));
        reading.setRecordedAt(TestData.at(5));
        reading.setEnergyLevel(new BigDecimal("64.25"));
        history.saveAndFlush(reading);
        em.clear();

        VehicleHistory loaded = history.findById(reading.getId()).orElseThrow();

        assertThat(loaded.getVehicle().getId()).isEqualTo(vehicle.getId());
        assertThat(loaded.getLatitude()).isEqualByComparingTo("40.630000");
        assertThat(loaded.getLongitude()).isEqualByComparingTo("-8.650000");
        assertThat(loaded.getRecordedAt()).isEqualTo(TestData.at(5));
        assertThat(loaded.getEnergyLevel()).isEqualByComparingTo("64.25");
    }

    @Test
    void savesAndLoadsAMaintenanceTicket() {
        Company company = em.persist(TestData.company());
        Vehicle vehicle = em.persist(TestData.vehicle(company, null));
        MaintenanceTicket ticket = new MaintenanceTicket();
        ticket.setVehicle(vehicle);
        ticket.setCompany(company);
        ticket.setTitle("Flat tyre");
        ticket.setDescription("Synthetic problem report");
        ticket.setPriority(MaintenancePriority.LOW);
        ticket.setOpenedAt(TestData.NOW);
        ticket.setSlaDeadline(TestData.at(72 * 60));
        ticket.setStatus(ticketStatuses.findByStatus(MaintenanceTicketState.OPEN).orElseThrow());
        tickets.saveAndFlush(ticket);
        em.clear();

        MaintenanceTicket loaded = tickets.findById(ticket.getId()).orElseThrow();

        assertThat(loaded.getVehicle().getId()).isEqualTo(vehicle.getId());
        assertThat(loaded.getCompany().getId()).isEqualTo(company.getId());
        assertThat(loaded.getTitle()).isEqualTo("Flat tyre");
        assertThat(loaded.getDescription()).isEqualTo("Synthetic problem report");
        assertThat(loaded.getStatus().getStatus()).isEqualTo(MaintenanceTicketState.OPEN);
        assertThat(loaded.getPriority()).isEqualTo(MaintenancePriority.LOW); // SCRUM-66
        assertThat(loaded.getOpenedAt()).isEqualTo(TestData.NOW);
        assertThat(loaded.getSlaDeadline()).isEqualTo(TestData.at(72 * 60));
    }

    @Test
    void listsACompanysTicketsInTheGivenStatesByDeadline() { // SCRUM-66
        Company mine = em.persist(TestData.company());
        Company theirs = em.persist(TestData.company());
        Vehicle vehicle = em.persist(TestData.vehicle(mine, null));
        Vehicle theirVehicle = em.persist(vehicleWithCode(theirs, "VH-0002"));
        MaintenanceTicket later = withDeadline(ticket(mine, vehicle, MaintenanceTicketState.OPEN), 300);
        MaintenanceTicket sooner = withDeadline(ticket(mine, vehicle, MaintenanceTicketState.ASSIGNED), 60);
        withDeadline(ticket(mine, vehicle, MaintenanceTicketState.CLOSED), 30);
        withDeadline(ticket(theirs, theirVehicle, MaintenanceTicketState.OPEN), 10);
        em.flush();
        em.clear();

        List<MaintenanceTicket> listed = tickets.findByCompanyIdAndStatusStatusInOrderBySlaDeadlineAsc(mine.getId(),
                List.of(MaintenanceTicketState.OPEN, MaintenanceTicketState.ASSIGNED));

        assertThat(listed).extracting(MaintenanceTicket::getId).containsExactly(sooner.getId(), later.getId());
    }

    private MaintenanceTicket withDeadline(MaintenanceTicket ticket, long minutesFromNow) {
        ticket.setSlaDeadline(TestData.at(minutesFromNow));
        return em.persist(ticket);
    }

    @Test
    void listsOnlyTheVehiclesOfOneCompanySortedByCode() {
        Company mine = em.persist(TestData.company());
        Company theirs = em.persist(TestData.company());
        Vehicle second = em.persist(vehicleWithCode(mine, "VH-0002"));
        Vehicle first = em.persist(vehicleWithCode(mine, "VH-0001"));
        em.persist(vehicleWithCode(theirs, "VH-0000"));
        em.flush();

        assertThat(vehicles.findByCompanyIdOrderByCodeAsc(mine.getId()))
                .extracting(Vehicle::getId)
                .containsExactly(first.getId(), second.getId());
    }

    /** SCRUM-52 AC3: a vehicle code is unique on the platform, in any company, ignoring case. */
    @ParameterizedTest
    @CsvSource({"BUS-01, true", "bus-01, true", "Bus-01, true", "BUS-02, false"})
    void findsWhetherACodeIsInUseInAnyCompanyIgnoringCase(String code, boolean inUse) {
        Company theirs = em.persist(TestData.company());
        em.persistAndFlush(vehicleWithCode(theirs, "BUS-01"));

        assertThat(vehicles.existsByCodeIgnoreCase(code)).isEqualTo(inUse);
    }

    @Test
    void savesEveryEnergyTypeAndLicenceCategory() { // SCRUM-52: both are stored by name
        Company company = em.persist(TestData.company());
        for (EnergyType energy : EnergyType.values()) {
            for (LicenceCategory licence : LicenceCategory.values()) {
                Vehicle vehicle = vehicleWithCode(company, energy + "-" + licence);
                vehicle.setEnergyType(energy);
                vehicle.setLicenceCategory(licence);
                vehicles.saveAndFlush(vehicle);
                em.clear();

                Vehicle loaded = vehicles.findById(vehicle.getId()).orElseThrow();
                assertThat(loaded.getEnergyType()).isEqualTo(energy);
                assertThat(loaded.getLicenceCategory()).isEqualTo(licence);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"OPEN, true", "ASSIGNED, true", "IN_PROGRESS, true", "CLOSED, false", "CANCELLED, false"})
    void findsWhetherAVehicleHasATicketInSomeStates(MaintenanceTicketState state, boolean open) {
        Company company = em.persist(TestData.company());
        Vehicle vehicle = em.persist(TestData.vehicle(company, null));
        Vehicle other = em.persist(TestData.vehicle(company, null));
        em.persist(ticket(company, vehicle, state));
        em.persist(ticket(company, other, MaintenanceTicketState.OPEN));
        em.flush();

        List<MaintenanceTicketState> openStates = List.of(
                MaintenanceTicketState.OPEN, MaintenanceTicketState.ASSIGNED, MaintenanceTicketState.IN_PROGRESS);

        assertThat(tickets.existsByVehicleIdAndStatusStatusIn(vehicle.getId(), openStates)).isEqualTo(open);
    }

    @Test
    void aVehicleWithoutTicketsHasNoOpenTicket() {
        Company company = em.persist(TestData.company());
        Vehicle vehicle = em.persistAndFlush(TestData.vehicle(company, null));

        assertThat(tickets.existsByVehicleIdAndStatusStatusIn(vehicle.getId(),
                List.of(MaintenanceTicketState.OPEN))).isFalse();
    }

    @Test
    void aVehicleIsRepairableUntilMarkedOtherwise() {
        Company company = em.persist(TestData.company());
        Vehicle repairable = vehicles.saveAndFlush(TestData.vehicle(company, null));
        Vehicle broken = TestData.vehicle(company, null);
        broken.setRepairable(false);
        vehicles.saveAndFlush(broken);
        em.clear();

        assertThat(vehicles.findById(repairable.getId()).orElseThrow().isRepairable()).isTrue();
        assertThat(vehicles.findById(broken.getId()).orElseThrow().isRepairable()).isFalse();
    }

    @Test
    void savesARetiredVehicle() {
        Company company = em.persist(TestData.company());
        Vehicle vehicle = TestData.vehicle(company, null);
        vehicle.setStatus(vehicleStatuses.findByStatus(VehicleState.RETIRED).orElseThrow());
        vehicles.saveAndFlush(vehicle);
        em.clear();

        assertThat(vehicles.findById(vehicle.getId()).orElseThrow().getStatus().getStatus())
                .isEqualTo(VehicleState.RETIRED);
    }

    private static Vehicle vehicleWithCode(Company company, String code) {
        Vehicle vehicle = TestData.vehicle(company, null);
        vehicle.setCode(code);
        return vehicle;
    }

    private MaintenanceTicket ticket(Company company, Vehicle vehicle, MaintenanceTicketState state) {
        MaintenanceTicket ticket = new MaintenanceTicket();
        ticket.setVehicle(vehicle);
        ticket.setCompany(company);
        ticket.setTitle("Synthetic problem");
        ticket.setPriority(MaintenancePriority.HIGH);
        ticket.setOpenedAt(TestData.NOW);
        ticket.setSlaDeadline(TestData.at(4 * 60));
        ticket.setStatus(ticketStatuses.findByStatus(state).orElseThrow());
        return ticket;
    }
}
