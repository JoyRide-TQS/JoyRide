package ua.tqs.joyride.dto.tourist;

import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.entity.operator.VehicleCategory;

/**
 * The choices of the trip search filters (SCRUM-58): every departure point, company and vehicle type on the platform,
 * with or without trips at the moment (a choice without trips finds none, AC2). Deactivated companies are left out.
 *
 * @param departurePoints by name; a name used by hubs of several companies is one choice with all their addresses
 * @param companies       by name
 * @param vehicleTypes    every type, so a new one appears in the web UI without changing it
 */
public record TripFilterOptionsResponse(
        List<DeparturePointOption> departurePoints,
        List<CompanyOption> companies,
        List<VehicleCategory> vehicleTypes) {

    /** A departure point: a hub name, as the search matches it, and where hubs with that name are. */
    public record DeparturePointOption(String name, List<String> addresses) {
    }

    /** A company that runs trips. */
    public record CompanyOption(UUID id, String name) {
    }
}
