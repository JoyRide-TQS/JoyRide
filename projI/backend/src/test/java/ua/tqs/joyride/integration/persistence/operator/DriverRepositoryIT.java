package ua.tqs.joyride.integration.persistence.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumSet;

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
import ua.tqs.joyride.entity.operator.LicenceCategory;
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

    @Test
    void savesAndLoadsSeveralLicenceCategories() { // SCRUM-56: a driver may hold several
        Driver driver = driver(companyA, "Ana", "Sample", "AV-123456");
        driver.setLicenceCategories(EnumSet.of(LicenceCategory.A, LicenceCategory.B, LicenceCategory.D));
        Driver saved = drivers.saveAndFlush(driver);
        em.clear();

        assertThat(drivers.findById(saved.getId()).orElseThrow().getLicenceCategories())
                .containsExactlyInAnyOrder(LicenceCategory.A, LicenceCategory.B, LicenceCategory.D);
    }

    @Test
    void savesAndLoadsAllLicenceCategories() {
        Driver driver = driver(companyA, "Ana", "Sample", "AV-123456");
        driver.setLicenceCategories(EnumSet.allOf(LicenceCategory.class));
        Driver saved = drivers.saveAndFlush(driver);
        em.clear();

        assertThat(drivers.findById(saved.getId()).orElseThrow().getLicenceCategories())
                .containsExactlyInAnyOrder(LicenceCategory.AM, LicenceCategory.A1, LicenceCategory.A2,
                        LicenceCategory.A, LicenceCategory.B, LicenceCategory.C, LicenceCategory.D,
                        LicenceCategory.BOAT);
    }

    @Test
    void deletingADriverDeletesTheirLicenceCategories() { // SCRUM-56: bulk deletes, as in tests, must work too
        Driver saved = drivers.saveAndFlush(driver(companyA, "Ana", "Sample", "AV-123456"));
        em.clear();

        drivers.deleteAllInBatch();

        assertThat(drivers.findById(saved.getId())).isEmpty();
        Number left = (Number) em.getEntityManager()
                .createNativeQuery("select count(*) from driver_licence_category where driver_id = :id")
                .setParameter("id", saved.getId())
                .getSingleResult();
        assertThat(left.longValue()).isZero();
    }

    @Test
    void databaseRefusesALicenceCategoryThePlatformDoesNotHave() { // SCRUM-56, as on vehicle.licence_category
        Driver saved = drivers.saveAndFlush(driver(companyA, "Ana", "Sample", "AV-123456"));

        assertThatThrownBy(() -> em.getEntityManager()
                .createNativeQuery("insert into driver_licence_category (driver_id, licence_category) "
                        + "values (:id, 'E')")
                .setParameter("id", saved.getId())
                .executeUpdate())
                .isInstanceOf(Exception.class);
    }

    private static Driver driver(Company company, String firstName, String lastName, String licenceNumber) {
        Driver driver = TestData.driver(company);
        driver.setFname(firstName);
        driver.setLname(lastName);
        driver.setLicenceNumber(licenceNumber);
        return driver;
    }
}
