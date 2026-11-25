package ua.tqs.joyride.repository.operator;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ua.tqs.joyride.entity.operator.CompanyRules;

/** The rules of use companies saved (SCRUM-70), by company id. */
@Repository
public interface CompanyRulesRepository extends JpaRepository<CompanyRules, UUID> {
}
