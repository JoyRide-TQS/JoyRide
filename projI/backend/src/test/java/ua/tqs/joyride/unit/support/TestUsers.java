package ua.tqs.joyride.unit.support;

import java.util.Set;
import java.util.UUID;

import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.Role;

/** Logged-in users for the unit tests, to be returned by the mocked CurrentUserProvider. */
public final class TestUsers {

    private TestUsers() {
    }

    public static CurrentUser operator(UUID userId, Company company) {
        return operator(userId, company.getId());
    }

    public static CurrentUser operator(UUID userId, UUID companyId) {
        return new CurrentUser(userId, companyId, Set.of(Role.OPERATOR));
    }

    public static CurrentUser tourist(UUID userId) {
        return new CurrentUser(userId, null, Set.of(Role.TOURIST));
    }
}
