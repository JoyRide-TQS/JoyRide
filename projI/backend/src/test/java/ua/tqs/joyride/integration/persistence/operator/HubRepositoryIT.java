package ua.tqs.joyride.integration.persistence.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.HubRepository;
import ua.tqs.joyride.repository.operator.VehicleRepository;

/**
 * Company-scoped hub queries and the unique hub name per company (SCRUM-50).
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class HubRepositoryIT {

    @Autowired
    private HubRepository hubs;

    @Autowired
    private VehicleRepository vehicles;

    @Autowired
    private TestEntityManager em;

    private Company companyA;
    private Company companyB;

    @BeforeEach
    void setUp() {
        companyA = em.persist(TestData.company());
        companyB = em.persist(TestData.company());
    }

    @Test
    void listsOnlyTheHubsOfOneCompanySortedByName() {
        Hub ovar = em.persist(hub(companyA, "Ovar Hub"));
        Hub aveiro = em.persist(hub(companyA, "Aveiro Hub"));
        em.persist(hub(companyB, "Porto Hub"));
        em.flush();

        assertThat(hubs.findByCompanyIdOrderByNameAsc(companyA.getId()))
                .extracting(Hub::getId)
                .containsExactly(aveiro.getId(), ovar.getId());
    }

    @Test
    void findsANameInTheSameCompanyIgnoringCase() {
        em.persistAndFlush(hub(companyA, "Aveiro Hub"));

        assertThat(hubs.existsByCompanyIdAndNameIgnoreCase(companyA.getId(), "AVEIRO HUB")).isTrue();
        assertThat(hubs.existsByCompanyIdAndNameIgnoreCase(companyA.getId(), "Ovar Hub")).isFalse();
        assertThat(hubs.existsByCompanyIdAndNameIgnoreCase(companyB.getId(), "Aveiro Hub")).isFalse();
    }

    @Test
    void ignoresTheHubBeingEditedWhenLookingForTheSameName() {
        Hub aveiro = em.persistAndFlush(hub(companyA, "Aveiro Hub"));
        Hub ovar = em.persistAndFlush(hub(companyA, "Ovar Hub"));

        assertThat(hubs.existsByCompanyIdAndNameIgnoreCaseAndIdNot(companyA.getId(), "aveiro hub", aveiro.getId()))
                .isFalse();
        assertThat(hubs.existsByCompanyIdAndNameIgnoreCaseAndIdNot(companyA.getId(), "aveiro hub", ovar.getId()))
                .isTrue();
    }

    @Test
    void databaseRefusesTheSameNameTwiceInOneCompanyIgnoringCase() {
        em.persistAndFlush(hub(companyA, "Aveiro Hub"));

        assertThatThrownBy(() -> hubs.saveAndFlush(hub(companyA, "aveiro hub")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseRefusesOpeningTimeEqualToClosingTime() {
        Hub sameHours = hub(companyA, "Same Hours Hub");
        sameHours.setOpeningHours(LocalTime.of(9, 0));
        sameHours.setClosingHours(LocalTime.of(9, 0));

        assertThatThrownBy(() -> hubs.saveAndFlush(sameHours))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void anotherCompanyMayUseTheSameName() {
        em.persistAndFlush(hub(companyA, "Aveiro Hub"));

        Hub saved = hubs.saveAndFlush(hub(companyB, "Aveiro Hub"));

        assertThat(saved.getId()).isNotNull();
    }

    @Test
    void countsTheVehiclesStoredInAHub() {
        Hub aveiro = em.persist(hub(companyA, "Aveiro Hub"));
        Hub ovar = em.persist(hub(companyA, "Ovar Hub"));
        em.persist(TestData.vehicle(companyA, aveiro));
        em.persist(TestData.vehicle(companyA, aveiro));
        em.persist(TestData.vehicle(companyA, ovar));
        em.flush();

        assertThat(vehicles.countByHubId(aveiro.getId())).isEqualTo(2);
        assertThat(vehicles.countByHubId(ovar.getId())).isEqualTo(1);
    }

    private static Hub hub(Company company, String name) {
        Hub hub = TestData.hub(company, null);
        hub.setName(name);
        return hub;
    }
}
