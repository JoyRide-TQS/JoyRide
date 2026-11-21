package ua.tqs.joyride.security;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Temporary stand-in for the identity provider, active only in the {@code dev} profile, until Keycloak is
 * integrated: every request acts as the user set in {@code joyride.dev.user} (env {@code JOYRIDE_DEV_USER})
 * and, for an operator, the company in {@code joyride.dev.company} (env {@code JOYRIDE_DEV_COMPANY}).
 */
@Component
@Profile("dev")
public class DevCurrentUserProvider implements CurrentUserProvider {

    private final CurrentUser user;

    public DevCurrentUserProvider(@Value("${joyride.dev.user}") UUID userId,
            @Value("${joyride.dev.company:}") UUID companyId) {
        this.user = new CurrentUser(userId, companyId);
    }

    @Override
    public CurrentUser currentUser() {
        return user;
    }
}
