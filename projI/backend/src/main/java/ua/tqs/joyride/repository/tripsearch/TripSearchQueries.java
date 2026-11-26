package ua.tqs.joyride.repository.tripsearch;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.entity.operator.VehicleCategory;

/**
 * Trip search (SCRUM-58): a Spring Data fragment of {@link ua.tqs.joyride.repository.TripRepository}, which extends
 * this interface, so callers use the trip repository. Spring finds the implementation by its name,
 * {@link TripSearchQueriesImpl} (this interface's name + "Impl").
 */
public interface TripSearchQueries {

    /**
     * Scheduled trips that have not started, starting at {@code notBefore} or later and, when given, before
     * {@code before}, matching the other filters when they are not null ({@code departurePoint} is the whole hub
     * name, ignoring case), soonest first. Each comes with the seats held by its bookings: paid ones, and unpaid ones
     * whose deadline to pay is not before {@code now} (BR15); company, hub and vehicle type are loaded in the same
     * query. Each company's booking cutoff (BR12) is applied by the caller.
     */
    List<TripSearchRow> searchAvailable(Instant notBefore, Instant before, UUID companyId,
            VehicleCategory vehicleType, String departurePoint, Instant now);
}
