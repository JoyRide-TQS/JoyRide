package ua.tqs.joyride.dto.admin;

import java.util.UUID;

import ua.tqs.joyride.entity.operator.Company;

/** A company, as the admin sees it (SCRUM-48). */
public record CompanyResponse(UUID id, String name, String email, String nif, boolean active) {

    public static CompanyResponse from(Company company) {
        return new CompanyResponse(
            company.getId(), company.getName(), company.getEmail(), company.getNif(), company.isActive());
    }
}
