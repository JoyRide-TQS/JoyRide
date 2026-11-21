package ua.tqs.joyride.dto.tourist;

import java.util.List;
import java.util.UUID;

/**
 * The choices of the trip search filters (SCRUM-58): the departure points and companies of the trips that can still
 * be booked, so every choice finds at least one trip.
 *
 * @param departurePoints by name; a name used by hubs of several companies is one choice with all their addresses
 * @param companies       by name
 */
public record TripFilterOptionsResponse(List<DeparturePointOption> departurePoints, List<CompanyOption> companies) {

    /** A departure point: a hub name, as the search matches it, and where hubs with that name are. */
    public record DeparturePointOption(String name, List<String> addresses) {
    }

    /** A company that runs trips. */
    public record CompanyOption(UUID id, String name) {
    }
}
