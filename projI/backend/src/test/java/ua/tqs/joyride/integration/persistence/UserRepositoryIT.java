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
import ua.tqs.joyride.entity.admin.Admin;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.repository.admin.AdminRepository;
import ua.tqs.joyride.repository.UserRepository;

@DataJpaTest
@Import(TestcontainersConfiguration.class)
class UserRepositoryIT {

    @Autowired
    private UserRepository users;

    @Autowired
    private AdminRepository admins;

    @Autowired
    private TestEntityManager em;

    @Test
    void savesAndLoadsAUser() {
        User user = TestData.user();
        users.saveAndFlush(user);
        em.clear();

        User loaded = users.findById(user.getId()).orElseThrow();

        assertThat(loaded.getExternalId()).isEqualTo(user.getExternalId());
        assertThat(loaded.getCreatedAt()).isNotNull();
    }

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
    void adminSharesTheIdOfItsUser() {
        User user = users.save(TestData.user());
        Admin admin = new Admin();
        admin.setUser(user);
        admins.saveAndFlush(admin);
        em.clear();

        Admin loaded = admins.findById(user.getId()).orElseThrow();

        assertThat(loaded.getUserId()).isEqualTo(user.getId());
        assertThat(loaded.getUser().getExternalId()).isEqualTo(user.getExternalId());
    }
}
