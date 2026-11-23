package ua.tqs.joyride.dto.admin;

import java.util.List;

/**
 * One page of accounts (SCRUM-48).
 *
 * @param total number of accounts that match the search, in every page
 */
public record AccountPageResponse(List<AccountResponse> items, long total, int page, int size) {

    public AccountPageResponse {
        items = List.copyOf(items);
    }
}
