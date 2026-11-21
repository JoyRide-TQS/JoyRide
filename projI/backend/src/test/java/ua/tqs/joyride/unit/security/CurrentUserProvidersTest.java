package ua.tqs.joyride.unit.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import ua.tqs.joyride.exception.AuthenticationRequiredException;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.DevCurrentUserProvider;
import ua.tqs.joyride.security.NoCurrentUserProvider;

/**
 * Until Keycloak is integrated, the dev profile uses a configured user and every other profile has none.
 */
class CurrentUserProvidersTest {

    @Test
    void devProviderReturnsTheConfiguredUserAndCompany() {
        UUID userId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();

        CurrentUser user = new DevCurrentUserProvider(userId, companyId).currentUser();

        assertThat(user.userId()).isEqualTo(userId);
        assertThat(user.companyId()).isEqualTo(companyId);
    }

    @Test
    void devProviderWithoutACompanyIsNotAnOperator() {
        CurrentUser user = new DevCurrentUserProvider(UUID.randomUUID(), null).currentUser();

        assertThat(user.companyId()).isNull();
    }

    @Test
    void withoutAnIdentityProviderNobodyIsLoggedIn() {
        NoCurrentUserProvider provider = new NoCurrentUserProvider();

        assertThatThrownBy(provider::currentUser)
                .isInstanceOf(AuthenticationRequiredException.class);
    }
}
