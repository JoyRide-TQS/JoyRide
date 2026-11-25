package ua.tqs.joyride.service.operator;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.operator.CompanyRulesRequest;
import ua.tqs.joyride.dto.operator.CompanyRulesResponse;
import ua.tqs.joyride.entity.operator.CompanyRules;
import ua.tqs.joyride.exception.ForbiddenException;
import ua.tqs.joyride.repository.operator.CompanyRulesRepository;
import ua.tqs.joyride.security.CurrentUserProvider;

/**
 * The rules of use of each company (SCRUM-70). An operator reads and saves those of their own company only (AC14); a
 * company that never saved its rules has the platform's defaults (AC1). The other services read a company's rules
 * with {@link #rulesOf(UUID)} when they apply them: new rules apply to what is created after (AC12).
 */
@Service
public class CompanyRulesService implements RulesOfUseLookup {

    private final CompanyRulesRepository rules;
    private final CurrentUserProvider currentUser;

    public CompanyRulesService(CompanyRulesRepository rules, CurrentUserProvider currentUser) {
        this.rules = rules;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public CompanyRulesResponse mine() {
        return CompanyRulesResponse.from(rulesOf(operatorCompanyId()));
    }

    @Transactional
    public CompanyRulesResponse saveMine(CompanyRulesRequest request) {
        UUID companyId = operatorCompanyId();
        CompanyRules saved = rules.findById(companyId).orElseGet(() -> new CompanyRules(companyId));
        saved.setMinTripMinutes(request.minTripMinutes());
        saved.setMaxTripMinutes(request.maxTripMinutes());
        saved.setBookingCutoffMinutes(request.bookingCutoffMinutes());
        saved.setPaymentHoldMinutes(request.paymentHoldMinutes());
        saved.setMinEnergyLevel(request.minEnergyLevel());
        saved.setTurnaroundGapMinutes(request.turnaroundGapMinutes());
        return CompanyRulesResponse.from(RulesOfUse.of(rules.save(saved)));
    }

    @Override
    @Transactional(readOnly = true)
    public RulesOfUse rulesOf(UUID companyId) {
        return rules.findById(companyId).map(RulesOfUse::of).orElseGet(RulesOfUse::defaults);
    }

    private UUID operatorCompanyId() {
        UUID companyId = currentUser.currentUser().companyId();
        if (companyId == null) {
            throw new ForbiddenException("Only operators can manage their company's rules of use.");
        }
        return companyId;
    }
}
