package ua.tqs.joyride.integration.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.admin.Admin;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.admin.AdminRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;

/**
 * User lookup, unique external id constraint and shared primary keys ({@code @MapsId}) of user profiles.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class UserRepositoryIT {

    @Autowired
    private UserRepository users;

    @Autowired
    private AdminRepository admins;

    @Autowired
    private OperatorRepository operators;

    @Autowired
    private TestEntityManager em;

    @Test
    void findsTheUserBehindAnAccessToken() {
        User user = users.saveAndFlush(TestData.user());
        em.clear();

        assertThat(users.findByExternalId(user.getExternalId())).get().extracting(User::getId).isEqualTo(user.getId());
        assertThat(users.findByExternalId("unknown-subject")).isEmpty();
    }

    @Test
    void externalIdMustBeUnique() {
        User first = users.saveAndFlush(TestData.user());

        User second = TestData.user();
        second.setExternalId(first.getExternalId());

        assertThatThrownBy(() -> users.saveAndFlush(second)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void adminAndOperatorProfilesShareTheIdOfTheirUser() {
        User adminUser = users.save(TestData.user());
        Admin admin = new Admin();
        admin.setUser(adminUser);
        admins.saveAndFlush(admin);

        Company company = em.persist(TestData.company());
        User operatorUser = users.save(TestData.user());
        Operator operator = new Operator();
        operator.setUser(operatorUser);
        operator.setCompany(company);
        operators.saveAndFlush(operator);
        em.clear();

        Admin loadedAdmin = admins.findById(adminUser.getId()).orElseThrow();
        assertThat(loadedAdmin.getUserId()).isEqualTo(adminUser.getId());
        assertThat(loadedAdmin.getUser().getExternalId()).isEqualTo(adminUser.getExternalId());

        Operator loadedOperator = operators.findById(operatorUser.getId()).orElseThrow();
        assertThat(loadedOperator.getUserId()).isEqualTo(operatorUser.getId());
        assertThat(loadedOperator.getCompany().getId()).isEqualTo(company.getId());
    }
}
