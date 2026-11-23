package ua.tqs.joyride.identity;

import java.util.Set;

import ua.tqs.joyride.security.Role;

/**
 * An account to create in the identity provider.
 *
 * @param temporaryPassword the first password; the person must change it at their first login
 */
public record NewAccount(String email, String firstName, String lastName, String temporaryPassword, Set<Role> roles) {

    public NewAccount {
        roles = Set.copyOf(roles);
    }

    /** Never shows the password, so it cannot end up in a log. */
    @Override
    public String toString() {
        return "NewAccount[email=" + email + ", firstName=" + firstName + ", lastName=" + lastName
            + ", temporaryPassword=****, roles=" + roles + "]";
    }
}
