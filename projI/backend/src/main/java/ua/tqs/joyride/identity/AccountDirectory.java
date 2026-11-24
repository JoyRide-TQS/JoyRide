package ua.tqs.joyride.identity;

import java.util.Optional;
import java.util.Set;

import ua.tqs.joyride.security.Role;

/**
 * Port: the accounts of the identity provider (Keycloak), which owns credentials, identity data (email, names, birth
 * date), roles and whether an account may log in. The admin services manage accounts only through this port, so a
 * change of identity provider only changes the adapter (SCRUM-48).
 * <p>
 * Accounts are identified by their id in the identity provider: the {@code sub} claim of their access tokens, kept
 * in {@code users.external_id}.
 */
public interface AccountDirectory {

    /**
     * Creates an account that can log in with a temporary password, which the person must change at their first
     * login. The password is passed on once and never stored or logged.
     *
     * @return the id of the new account
     * @throws ua.tqs.joyride.exception.DuplicateResourceException if an account already has this email
     */
    String createAccount(NewAccount account);

    /** The account with this id, or empty if there is none. */
    Optional<DirectoryAccount> findAccount(String id);

    /**
     * One page of accounts, by email.
     *
     * @param search text to look for in the email or names; null or blank for every account
     * @param first  index of the first account of the page
     * @param max    maximum number of accounts in the page
     */
    AccountPage listAccounts(String search, int first, int max);

    /**
     * Changes the email (also the login name) and names of an account.
     *
     * @throws ua.tqs.joyride.exception.DuplicateResourceException if another account already has this email
     */
    void updateProfile(String id, String email, String firstName, String lastName);

    /** Leaves the account with exactly these JoyRide roles. */
    void setRoles(String id, Set<Role> roles);

    /** Enables or disables the account. A disabled account cannot log in, and its sessions are ended. */
    void setEnabled(String id, boolean enabled);

    /** Deletes the account; only used to undo a registration that failed. */
    void deleteAccount(String id);
}
