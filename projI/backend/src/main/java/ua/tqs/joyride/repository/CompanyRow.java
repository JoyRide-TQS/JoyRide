package ua.tqs.joyride.repository;

import java.util.UUID;

import ua.tqs.joyride.repository.operator.CompanyRepository;

/** A company's id and name, from {@link CompanyRepository#findActiveCompanies}. */
public record CompanyRow(UUID id, String name) {
}
