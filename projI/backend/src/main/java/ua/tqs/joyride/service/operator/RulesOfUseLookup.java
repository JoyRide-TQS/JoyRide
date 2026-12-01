package ua.tqs.joyride.service.operator;

import java.util.UUID;

/**
 * Where the services read a company's rules of use when they apply them (SCRUM-70): {@link CompanyRulesService}, or,
 * in unit tests, a lambda such as {@code companyId -> RulesOfUse.defaults()}.
 */
@FunctionalInterface
public interface RulesOfUseLookup {

    /** The company's rules: those it saved, or the platform's defaults. */
    RulesOfUse rulesOf(UUID companyId);
}
