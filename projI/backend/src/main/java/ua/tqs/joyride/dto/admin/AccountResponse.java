package ua.tqs.joyride.dto.admin;

import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.identity.DirectoryAccount;
import ua.tqs.joyride.security.Role;

/**
 * An account, as the admin sees it (SCRUM-48): its data in Keycloak and, for operators, their company.
 *
 * @param id          id of the account in Keycloak (the {@code sub} claim of its tokens)
 * @param enabled     false if the account was deactivated: it cannot log in
 * @param companyId   the operator's company; null for other accounts, or an operator without one
 * @param companyName name of that company
 */
public record AccountResponse(
        String id, String email, String firstName, String lastName, boolean enabled, List<Role> roles,
        UUID companyId, String companyName) {

    public AccountResponse {
        roles = List.copyOf(roles);
    }

    public static AccountResponse from(DirectoryAccount account, Company company) {
        // Only operators are shown with a company
        Company shown = account.roles().contains(Role.OPERATOR) ? company : null;
        return new AccountResponse(account.id(), account.email(), account.firstName(), account.lastName(),
                account.enabled(), account.roles().stream().sorted().toList(),
                shown == null ? null : shown.getId(), shown == null ? null : shown.getName());
    }
}
