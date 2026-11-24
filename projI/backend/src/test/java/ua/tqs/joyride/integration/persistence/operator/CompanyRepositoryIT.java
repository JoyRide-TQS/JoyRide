package ua.tqs.joyride.integration.persistence.operator;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.operator.LicenceCategory;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.DriverRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;

/**
 * A company and its staff: operators and drivers.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class CompanyRepositoryIT {

    @Autowired
    private CompanyRepository companies;

    @Autowired
    private OperatorRepository operators;

    @Autowired
    private DriverRepository drivers;

    @Autowired
    private TestEntityManager em;

    @Test
    void savesAndLoadsACompany() {
        Company company = companies.saveAndFlush(TestData.company());
        em.clear();

        Company loaded = companies.findById(company.getId()).orElseThrow();

        assertThat(loaded.getName()).isEqualTo(company.getName()).startsWith("Test Company");
        assertThat(loaded.getEmail()).isEqualTo(company.getEmail());
        assertThat(loaded.getNif()).isEqualTo(company.getNif()).hasSize(9);
        assertThat(loaded.getStripeAccountId()).isEqualTo("acct_test_0001");
        assertThat(loaded.isActive()).isTrue();
    }

    @Test
    void operatorSharesTheIdOfItsUserAndBelongsToACompany() {
        Company company = em.persist(TestData.company());
        User user = em.persist(TestData.user());
        Operator operator = new Operator();
        operator.setUser(user);
        operator.setCompany(company);
        operators.saveAndFlush(operator);
        em.clear();

        Operator loaded = operators.findById(user.getId()).orElseThrow();

        assertThat(loaded.getUserId()).isEqualTo(user.getId());
        assertThat(loaded.getUser().getExternalId()).isEqualTo(user.getExternalId());
        assertThat(loaded.getCompany().getId()).isEqualTo(company.getId());
    }

    @Test
    void savesAndLoadsADriver() {
        Company company = em.persist(TestData.company());
        Driver driver = drivers.saveAndFlush(TestData.driver(company));
        em.clear();

        Driver loaded = drivers.findById(driver.getId()).orElseThrow();

        assertThat(loaded.getLicenceNumber()).isEqualTo("TEST-000001");
        assertThat(loaded.getLicenceCategories()).containsExactly(LicenceCategory.B);
        assertThat(loaded.getLicenceExpiry()).isEqualTo(LocalDate.of(2030, 12, 31));
        assertThat(loaded.getFname()).isEqualTo("Test");
        assertThat(loaded.getLname()).isEqualTo("Driver");
        assertThat(loaded.getCompany().getId()).isEqualTo(company.getId());
    }
}
