package ua.tqs.joyride.support;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

import ua.tqs.joyride.exception.DuplicateResourceException;
import ua.tqs.joyride.identity.AccountDirectory;
import ua.tqs.joyride.identity.AccountPage;
import ua.tqs.joyride.identity.DirectoryAccount;
import ua.tqs.joyride.identity.NewAccount;
import ua.tqs.joyride.security.Role;

/**
 * Test stand-in for Keycloak's accounts (SCRUM-48), with its rules that matter to JoyRide: emails are unique ignoring
 * case (BR2), a disabled account cannot log in, and an account created with a temporary password must change it at
 * its first login. The real adapter is tested against Keycloak in {@code KeycloakAccountDirectoryIT}.
 */
public class InMemoryAccountDirectory implements AccountDirectory {

    /** An account as Keycloak keeps it. */
    private record Stored(DirectoryAccount account, String password, boolean temporaryPassword) {
    }

    private final Map<String, Stored> accounts = new ConcurrentHashMap<>();

    /** Forgets every account; called before each scenario. */
    public void reset() {
        accounts.clear();
    }

    /** An account that already exists in Keycloak, e.g. a tourist who signed up; returns its id. */
    public String addAccount(String email, Set<Role> roles, LocalDate birthDate) {
        return addAccount(UUID.randomUUID().toString(), email, roles, birthDate);
    }

    /** An account with a known id, e.g. the one of the logged-in user's token. */
    public String addAccount(String id, String email, Set<Role> roles, LocalDate birthDate) {
        ensureEmailFree(email, null);
        accounts.put(id, new Stored(
            new DirectoryAccount(id, email.toLowerCase(Locale.ROOT), "Test", "User", birthDate, true, roles),
            UUID.randomUUID().toString(), false));
        return id;
    }

    public Optional<DirectoryAccount> findByEmail(String email) {
        return accounts.values().stream()
            .map(Stored::account)
            .filter(account -> account.email().equalsIgnoreCase(email))
            .findFirst();
    }

    public List<DirectoryAccount> all() {
        return accounts.values().stream().map(Stored::account).toList();
    }

    /** Whether the account was created with a temporary password, which must be changed at the first login. */
    public boolean mustChangePassword(String email) {
        return storedByEmail(email).temporaryPassword();
    }

    /** Whether Keycloak would let this account log in. */
    public boolean canLogIn(String email) {
        return storedByEmail(email).account().enabled();
    }

    @Override
    public String createAccount(NewAccount account) {
        ensureEmailFree(account.email(), null);
        String id = UUID.randomUUID().toString();
        accounts.put(id, new Stored(new DirectoryAccount(id, account.email().toLowerCase(Locale.ROOT),
            account.firstName(), account.lastName(), null, true, account.roles()), account.temporaryPassword(), true));
        return id;
    }

    @Override
    public Optional<DirectoryAccount> findAccount(String id) {
        return Optional.ofNullable(accounts.get(id)).map(Stored::account);
    }

    @Override
    public AccountPage listAccounts(String search, int first, int max) {
        String text = search == null ? "" : search.strip().toLowerCase(Locale.ROOT);
        List<DirectoryAccount> matching = all().stream()
            .filter(account -> (account.email() + " " + account.firstName() + " " + account.lastName())
                .toLowerCase(Locale.ROOT).contains(text))
            .sorted(Comparator.comparing(DirectoryAccount::email))
            .toList();
        List<DirectoryAccount> page = matching.stream().skip(first).limit(max).toList();
        return new AccountPage(page, matching.size());
    }

    @Override
    public void updateProfile(String id, String email, String firstName, String lastName) {
        ensureEmailFree(email, id);
        update(id, account -> new DirectoryAccount(id, email.toLowerCase(Locale.ROOT), firstName, lastName,
            account.birthDate(), account.enabled(), account.roles()));
    }

    @Override
    public void setRoles(String id, Set<Role> roles) {
        update(id, account -> new DirectoryAccount(id, account.email(), account.firstName(), account.lastName(),
            account.birthDate(), account.enabled(), roles.isEmpty() ? EnumSet.noneOf(Role.class) : roles));
    }

    @Override
    public void setEnabled(String id, boolean enabled) {
        update(id, account -> new DirectoryAccount(id, account.email(), account.firstName(), account.lastName(),
            account.birthDate(), enabled, account.roles()));
    }

    @Override
    public void deleteAccount(String id) {
        accounts.remove(id);
    }

    private void update(String id, UnaryOperator<DirectoryAccount> change) {
        accounts.computeIfPresent(id, (key, stored) ->
            new Stored(change.apply(stored.account()), stored.password(), stored.temporaryPassword()));
    }

    private void ensureEmailFree(String email, String exceptId) {
        boolean taken = accounts.values().stream()
            .map(Stored::account)
            .anyMatch(account -> account.email().equalsIgnoreCase(email) && !account.id().equals(exceptId));
        if (taken) {
            throw new DuplicateResourceException("An account with the email " + email + " already exists.");
        }
    }

    private Stored storedByEmail(String email) {
        return accounts.values().stream()
            .filter(stored -> stored.account().email().equalsIgnoreCase(email))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("No account " + email));
    }
}
