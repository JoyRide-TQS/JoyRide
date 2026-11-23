package ua.tqs.joyride.identity;

import java.util.List;

/**
 * One page of accounts.
 *
 * @param accounts the accounts of the page
 * @param total    number of accounts that match the search, in every page
 */
public record AccountPage(List<DirectoryAccount> accounts, long total) {

    public AccountPage {
        accounts = List.copyOf(accounts);
    }
}
