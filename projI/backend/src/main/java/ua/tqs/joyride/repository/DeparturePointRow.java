package ua.tqs.joyride.repository;

/** A hub's name and address, from {@link TripRepository#findDeparturePointsOfAvailableTrips}. */
public record DeparturePointRow(String name, String address) {
}
