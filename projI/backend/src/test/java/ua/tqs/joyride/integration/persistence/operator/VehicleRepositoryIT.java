package ua.tqs.joyride.integration.persistence.operator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.EnergyType;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.MaintenancePriority;
import ua.tqs.joyride.entity.operator.MaintenanceTicket;
import ua.tqs.joyride.entity.operator.MaintenanceTicketState;
import ua.tqs.joyride.entity.operator.Vehicle;
import ua.tqs.joyride.entity.operator.VehicleState;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.MaintenanceTicketRepository;
import ua.tqs.joyride.repository.operator.MaintenanceTicketStatusRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;
import ua.tqs.joyride.repository.operator.VehicleStatusRepository;

/**
 * Vehicle and maintenance ticket queries and database constraints on PostgreSQL.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class VehicleRepositoryIT {

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private MaintenanceTicketRepository tickets;

    @Autowired
    private MaintenanceTicketStatusRepository ticketStatuses;

    @Autowired
    private VehicleStatusRepository vehicleStatuses;

    @Autowired
    private TestEntityManager em;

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

    /** SCRUM-429: the fleet the simulator's scenario must have is every vehicle with a code, by code. */
    @Test
    void theSimulatorsFleetIsEveryVehicleWithACodeByCode() {
        Company mine = em.persist(TestData.company());
        Company theirs = em.persist(TestData.company());
        Vehicle second = em.persist(vehicleWithCode(mine, "SIM-0002"));
        Vehicle first = em.persist(vehicleWithCode(theirs, "SIM-0001"));
        Vehicle noCode = em.persist(vehicleWithCode(mine, null));
        em.flush();
        em.clear();

        List<Vehicle> fleet = vehicles.findAllWithCodeForScenario();

        assertThat(fleet).extracting(Vehicle::getId).containsSubsequence(first.getId(), second.getId())
            .doesNotContain(noCode.getId());
        assertThat(fleet).extracting(Vehicle::getCode).doesNotContainNull();
    }

    /** SCRUM-429: a retired vehicle left the fleet, so the simulator's scenario does not get it. */
    @Test
    void theSimulatorsFleetLeavesOutRetiredVehicles() {
        Company company = em.persist(TestData.company());
        Vehicle available = vehicleWithCode(company, "SIM-0003");
        available.setStatus(vehicleStatuses.findByStatus(VehicleState.AVAILABLE).orElseThrow());
        em.persist(available);
        Vehicle retired = vehicleWithCode(company, "SIM-0004");
        retired.setStatus(vehicleStatuses.findByStatus(VehicleState.RETIRED).orElseThrow());
        em.persist(retired);
        em.flush();
        em.clear();

        List<Vehicle> fleet = vehicles.findAllWithCodeForScenario();

        assertThat(fleet).extracting(Vehicle::getId).contains(available.getId()).doesNotContain(retired.getId());
        assertThat(fleet).filteredOn(vehicle -> vehicle.getId().equals(available.getId()))
                .extracting(vehicle -> vehicle.getStatus().getStatus()).containsExactly(VehicleState.AVAILABLE);
    }

    /** Verifies PostgreSQL CHECK constraints accept every EnergyType and LicenceCategory enum value. */
    @Test
    void databaseConstraintsAcceptEveryEnergyTypeAndLicenceCategory() {
        Company company = em.persist(TestData.company());
        EnergyType[] energies = EnergyType.values();
        LicenceCategory[] licences = LicenceCategory.values();
        int count = Math.max(energies.length, licences.length);
        for (int i = 0; i < count; i++) {
            EnergyType energy = energies[i % energies.length];
            LicenceCategory licence = licences[i % licences.length];
            Vehicle vehicle = vehicleWithCode(company, "CHK-" + i);
            vehicle.setEnergyType(energy);
            vehicle.setLicenceCategory(licence);
            vehicles.saveAndFlush(vehicle);
            em.clear();

            Vehicle loaded = vehicles.findById(vehicle.getId()).orElseThrow();
            assertThat(loaded.getEnergyType()).isEqualTo(energy);
            assertThat(loaded.getLicenceCategory()).isEqualTo(licence);
        }
    }

    @Test
    void listsACompanysTicketsInTheGivenStatesByDeadline() {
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

    @ParameterizedTest
    @CsvSource({"OPEN, true", "ASSIGNED, true", "IN_PROGRESS, true", "CLOSED, false", "CANCELLED, false"})
    void findsAVehiclesTicketsInSomeStates(MaintenanceTicketState state, boolean open) {
        Company company = em.persist(TestData.company());
        Vehicle vehicle = em.persist(TestData.vehicle(company, null));
        Vehicle other = em.persist(TestData.vehicle(company, null));
        MaintenanceTicket ticket = em.persist(ticket(company, vehicle, state));
        em.persist(ticket(company, other, MaintenanceTicketState.OPEN));
        em.flush();

        List<MaintenanceTicketState> openStates = List.of(
            MaintenanceTicketState.OPEN, MaintenanceTicketState.ASSIGNED, MaintenanceTicketState.IN_PROGRESS);

        List<MaintenanceTicket> found = tickets.findByVehicleIdAndStatusStatusIn(vehicle.getId(), openStates);
        if (open) {
            assertThat(found).extracting(MaintenanceTicket::getId).containsExactly(ticket.getId());
        } else {
            assertThat(found).isEmpty();
        }
    }

    @Test
    void aVehicleWithoutTicketsHasNoOpenTicketAndDefaultsToRepairable() {
        Company company = em.persist(TestData.company());
        Vehicle vehicle = vehicles.saveAndFlush(TestData.vehicle(company, null));
        em.clear();

        assertThat(vehicles.findById(vehicle.getId()).orElseThrow().isRepairable()).isTrue();
        assertThat(tickets.findByVehicleIdAndStatusStatusIn(vehicle.getId(),
            List.of(MaintenanceTicketState.OPEN))).isEmpty();
    }

    private MaintenanceTicket withDeadline(MaintenanceTicket ticket, long minutesFromNow) {
        ticket.setSlaDeadline(TestData.at(minutesFromNow));
        return em.persist(ticket);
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
