package ua.tqs.joyride.dto.tourist;

import java.time.LocalDate;
import java.util.UUID;

import ua.tqs.joyride.entity.operator.VehicleCategory;

/**
 * Filters of the trip search (SCRUM-58); each one is optional (null means "any").
 *
 * @param date           day of departure, in Portuguese time
 * @param companyId      company that runs the trip
 * @param vehicleType    type of the trip's vehicle
 * @param departurePoint name of the hub the trip leaves from, ignoring case
 */
public record TripSearchFilters(LocalDate date, UUID companyId, VehicleCategory vehicleType, String departurePoint) {

    /** No filters: every upcoming trip. */
    public static TripSearchFilters none() {
        return new TripSearchFilters(null, null, null, null);
    }
}
