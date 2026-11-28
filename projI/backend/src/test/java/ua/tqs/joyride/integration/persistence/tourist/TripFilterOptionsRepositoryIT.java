package ua.tqs.joyride.integration.persistence.tourist;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Hub;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.CompanyRow;
import ua.tqs.joyride.repository.operator.DeparturePointRow;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.HubRepository;

/**
 * The choices of the trip search filters (SCRUM-58) on PostgreSQL: every hub and company on the platform, with or
 * without trips, but not those of deactivated companies.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class TripFilterOptionsRepositoryIT {

    @Autowired
    private HubRepository hubs;

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private TestEntityManager em;

    @Test
    void departurePointsAreTheHubsOfActiveCompaniesWithoutRepetitionsByName() {
        Company companyA = company("Company A", true);
        Company companyB = company("Company B", true);
        Company inactive = company("Company C", false);
        hub(companyA, "Hub Ria", "Canal Central, Aveiro");
        hub(companyA, "Hub Centro", "Praça do Peixe, Aveiro");
        hub(companyB, "Hub Centro", "Praça do Peixe, Aveiro"); // same name and address: one row
        hub(companyB, "Hub Estação", "Largo da Estação, Aveiro");
        hub(inactive, "Hub Closed", "Rua Fechada, Aveiro");
        flushAndClear();

        assertThat(hubs.findDeparturePointsOfActiveCompanies()).containsExactly(
                new DeparturePointRow("Hub Centro", "Praça do Peixe, Aveiro"),
                new DeparturePointRow("Hub Estação", "Largo da Estação, Aveiro"),
                new DeparturePointRow("Hub Ria", "Canal Central, Aveiro"));
    }

    @Test
    void companiesAreTheActiveOnesByNameWithOrWithoutTrips() {
        Company second = company("Company B", true);
        Company first = company("Company A", true);
        company("Company C", false);
        flushAndClear();

        assertThat(companies.findActiveCompanies()).containsExactly(
                new CompanyRow(first.getId(), "Company A"),
                new CompanyRow(second.getId(), "Company B"));
    }

    private Company company(String name, boolean active) {
        Company company = TestData.company();
        company.setName(name);
        company.setActive(active);
        return em.persist(company);
    }

    private void hub(Company company, String name, String address) {
        Hub hub = TestData.hub(company, null);
        hub.setName(name);
        hub.setAddress(address);
        em.persist(hub);
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }
}
