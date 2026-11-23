package ua.tqs.joyride.identity;

import java.time.LocalDate;
import java.util.Set;

import ua.tqs.joyride.security.Role;

/**
 * An account of the identity provider.
 *
 * @param id        id of the account (the {@code sub} claim of its access tokens)
 * @param email     email, also the login name
 * @param firstName may be null
 * @param lastName  may be null
 * @param birthDate asked on sign-up (tourists only); null if missing or not a valid date
 * @param enabled   false if the account was deactivated: it cannot log in
 * @param roles     the JoyRide roles of the account, including those it gets through default roles
 */
public record DirectoryAccount(
        String id, String email, String firstName, String lastName, LocalDate birthDate, boolean enabled,
        Set<Role> roles) {

    public DirectoryAccount {
        roles = Set.copyOf(roles);
    }
}
