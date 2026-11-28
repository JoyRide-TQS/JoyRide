package ua.tqs.joyride.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.admin.Admin;
import ua.tqs.joyride.entity.BaseEntity;
import ua.tqs.joyride.entity.User;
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
    void unsavedEntityIsOnlyEqualToItself() {
        assertOnlyEqualToItself(TestData.company(), TestData.company());
    }

    @Test
    void unsavedProfileIsOnlyEqualToItself() {
        assertOnlyEqualToItself(new Tourist(), new Tourist());
    }

    @Test
    void entityHashCodeDoesNotChangeWhenSaved() {
        Company company = TestData.company();

        assertHashCodeSurvivesSaving(company);
        assertThat(company.getId()).isNotNull();
    }

    @Test
    void profileHashCodeDoesNotChangeWhenSaved() {
        Tourist tourist = touristOf(em.persist(TestData.user()));

        assertHashCodeSurvivesSaving(tourist);
        assertThat(tourist.getUserId()).isNotNull();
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
    void reloadedProfileIsEqualToTheSavedOne() {
        Tourist tourist = em.persistAndFlush(touristOf(em.persist(TestData.user())));
        em.clear();

        Tourist reloaded = em.find(Tourist.class, tourist.getUserId());

        assertThat(reloaded).isEqualTo(tourist).hasSameHashCodeAs(tourist);
    }

    @Test
    void entitiesOfDifferentTypesAreNeverEqual() {
        Company company = em.persist(TestData.company());
        Driver driver = em.persistAndFlush(TestData.driver(company));

        assertThat((Object) driver).isNotEqualTo(company);
    }

    @Test
    void profilesOfDifferentTypesAreNeverEqual() {
        Tourist tourist = em.persistAndFlush(touristOf(em.persist(TestData.user())));
        Admin admin = new Admin();
        admin.setUser(tourist.getUser());

        assertThat((Object) tourist).isNotEqualTo(admin);
    }

    /**
     * Equals contract of an unsaved entity: equal to itself, not to another unsaved instance, null or another type.
     * The values are typed as Object on purpose, so the comparisons are allowed by the compiler and by SonarQube.
     */
    private static void assertOnlyEqualToItself(Object entity, Object anotherOfTheSameType) {
        Object sameReference = entity;
        Object nothing = null;
        Object notAnEntity = "not an entity";

        assertThat(entity)
            .isEqualTo(sameReference)
            .isNotEqualTo(anotherOfTheSameType)
            .isNotEqualTo(nothing)
            .isNotEqualTo(notAnEntity);
    }

    /** Saving assigns the id, but must not change the hash code (or the entity is lost inside a HashSet). */
    private void assertHashCodeSurvivesSaving(Object entity) {
        int before = entity.hashCode();

        em.persistAndFlush(entity);

        assertThat(entity.hashCode()).isEqualTo(before);
    }

    private static Tourist touristOf(User user) {
        Tourist tourist = new Tourist();
        tourist.setUser(user);
        return tourist;
    }
}
