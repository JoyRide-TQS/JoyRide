package ua.tqs.joyride.repository.operator;

import java.util.UUID;


/** A company's id and name, from {@link CompanyRepository#findActiveCompanies}. */
public record CompanyRow(UUID id, String name) {
}
