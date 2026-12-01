package ua.tqs.joyride.repository.operator;

/** A hub's name and address, from {@link HubRepository#findDeparturePointsOfActiveCompanies}. */
public record DeparturePointRow(String name, String address) {
}
