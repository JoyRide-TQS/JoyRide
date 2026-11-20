package ua.tqs.joyride.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.Admin;
import ua.tqs.joyride.entity.BaseEntity;
import ua.tqs.joyride.entity.Role;
import ua.tqs.joyride.entity.UserProfile;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Driver;
import ua.tqs.joyride.entity.tourist.Tourist;

/**
 * Identity of entities ({@link BaseEntity} and {@link UserProfile}) across persistence states and Hibernate proxies.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class BaseEntityIT {

    @Autowired
    private TestEntityManager em;

    @Test
    void unsavedEntitiesAreOnlyEqualToThemselves() {
        Company first = TestData.company();
        Company second = TestData.company();

        assertThat(first).isEqualTo(first).isNotEqualTo(second).isNotEqualTo(null).isNotEqualTo("company");
        assertThat(first.getId()).isNull();
    }

    @Test
    void hashCodeDoesNotChangeWhenTheEntityIsSaved() {
        Company company = TestData.company();
        int before = company.hashCode();

        em.persistAndFlush(company);

        assertThat(company.getId()).isNotNull();
        assertThat(company.hashCode()).isEqualTo(before);
    }

    @Test
    void reloadedEntityAndLazyProxyAreEqualToTheSavedOne() {
        Company company = em.persistFlushFind(TestData.company());
        em.clear();

        Company reloaded = em.find(Company.class, company.getId());
        em.clear();
        Company proxy = em.getEntityManager().getReference(Company.class, company.getId());

        assertThat(Hibernate.isInitialized(proxy)).isFalse();
        assertThat(reloaded).isEqualTo(company).hasSameHashCodeAs(company);
        assertThat(proxy).isEqualTo(company).hasSameHashCodeAs(company);
    }

    @Test
    void entitiesOfDifferentTypesAreNeverEqual() {
        Company company = em.persist(TestData.company());
        Driver driver = em.persistAndFlush(TestData.driver(company));

        assertThat((Object) driver).isNotEqualTo(company);
    }

    @Test
    void profilesAreEqualWhenTheyShareTheSameUser() {
        Tourist unsaved = new Tourist();
        assertThat(unsaved).isEqualTo(unsaved).isNotEqualTo(new Tourist()).isNotEqualTo(null);

        Tourist tourist = new Tourist();
        tourist.setUser(em.persist(TestData.user(Role.TOURIST)));
        int before = tourist.hashCode();
        em.persistAndFlush(tourist);
        em.clear();

        Tourist reloaded = em.find(Tourist.class, tourist.getUserId());

        assertThat(reloaded).isEqualTo(tourist).hasSameHashCodeAs(tourist);
        assertThat(tourist.hashCode()).isEqualTo(before);
        assertThat((Object) reloaded).isNotEqualTo(new Admin());
    }
}
