package ua.tqs.joyride.repository;

import java.util.UUID;

/** A company's id and name, from {@link TripRepository#findCompaniesOfAvailableTrips}. */
public record CompanyRow(UUID id, String name) {
}
