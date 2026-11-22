package ua.tqs.joyride.repository;

import ua.tqs.joyride.repository.operator.HubRepository;

/** A hub's name and address, from {@link HubRepository#findDeparturePointsOfActiveCompanies}. */
public record DeparturePointRow(String name, String address) {
}
