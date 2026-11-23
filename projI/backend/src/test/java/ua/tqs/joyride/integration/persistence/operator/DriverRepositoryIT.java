package ua.tqs.joyride.integration.persistence.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.integration.persistence.TestData;
import ua.tqs.joyride.repository.operator.DriverRepository;

/**
 * Company-scoped driver queries and the licence number registered once per company (SCRUM-53, BR3, BR34). The
 * service stores licence numbers trimmed in upper case, so the database compares them exactly.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class DriverRepositoryIT {

    @Autowired
    private DriverRepository drivers;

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
    void listsOnlyTheDriversOfOneCompanySortedByLastThenFirstName() {
        Driver rui = em.persist(driver(companyA, "Rui", "Sample", "AV-000001"));
        Driver ana = em.persist(driver(companyA, "Ana", "Sample", "AV-000002"));
        Driver eva = em.persist(driver(companyA, "Eva", "Example", "AV-000003"));
        em.persist(driver(companyB, "Ivo", "Abacus", "PT-000001"));
        em.flush();

        assertThat(drivers.findByCompanyIdOrderByLnameAscFnameAsc(companyA.getId()))
                .extracting(Driver::getId)
                .containsExactly(eva.getId(), ana.getId(), rui.getId());
    }

    @Test
    void findsALicenceNumberOnlyInItsOwnCompany() {
        em.persistAndFlush(driver(companyA, "Ana", "Sample", "AV-123456"));

        assertThat(drivers.existsByCompanyIdAndLicenceNumber(companyA.getId(), "AV-123456")).isTrue();
        assertThat(drivers.existsByCompanyIdAndLicenceNumber(companyA.getId(), "AV-654321")).isFalse();
        assertThat(drivers.existsByCompanyIdAndLicenceNumber(companyB.getId(), "AV-123456")).isFalse();
    }

    @Test
    void databaseRefusesTheSameLicenceNumberTwiceInOneCompany() {
        em.persistAndFlush(driver(companyA, "Ana", "Sample", "AV-123456"));

        assertThatThrownBy(() -> drivers.saveAndFlush(driver(companyA, "Rui", "Sample", "AV-123456")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void anotherCompanyMayRegisterTheSameLicenceNumber() {
        em.persistAndFlush(driver(companyA, "Ana", "Sample", "AV-123456"));

        Driver saved = drivers.saveAndFlush(driver(companyB, "Rui", "Sample", "AV-123456"));

        assertThat(saved.getId()).isNotNull();
    }

    private static Driver driver(Company company, String firstName, String lastName, String licenceNumber) {
        Driver driver = TestData.driver(company);
        driver.setFname(firstName);
        driver.setLname(lastName);
        driver.setLicenceNumber(licenceNumber);
        return driver;
    }
}
