package ua.tqs.joyride.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import ua.tqs.joyride.entity.operator.VehicleCategory;

/** Trip search (SCRUM-58), part of {@link TripRepository}; implemented by {@link TripSearchQueriesImpl}. */
public interface TripSearchQueries {

    /**
     * Scheduled trips that have not started, starting at {@code notBefore} or later and, when given, before
     * {@code before}, matching the other filters when they are not null ({@code departurePoint} is the whole hub
     * name, ignoring case), soonest first. Each comes with the seats taken by its active bookings (pending payment or
     * confirmed); company, hub and vehicle type are loaded in the same query.
     */
    List<TripSearchRow> searchAvailable(Instant notBefore, Instant before, UUID companyId,
            VehicleCategory vehicleType, String departurePoint);
}
