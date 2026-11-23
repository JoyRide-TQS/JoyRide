package ua.tqs.joyride.service.admin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.admin.CompanyRegistrationRequest;
import ua.tqs.joyride.dto.admin.CompanyRequest;
import ua.tqs.joyride.dto.admin.CompanyResponse;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.exception.DuplicateResourceException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.identity.AccountDirectory;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;

/**
 * Companies, managed by an admin (SCRUM-48). A company is registered together with the account of its first operator
 * (created in Keycloak): both are created or neither is. Names are unique ignoring case and NIFs are unique.
 * Deactivating a company also deactivates the accounts of its operators, so they can no longer log in;
 * reactivating it activates them again.
 */
@Service
@Transactional
public class CompanyAdminService {

    private final CompanyRepository companies;
    private final OperatorRepository operators;
    private final AccountAdminService accounts;
    private final AccountDirectory directory;

    public CompanyAdminService(CompanyRepository companies, OperatorRepository operators,
            AccountAdminService accounts, AccountDirectory directory) {
        this.companies = companies;
        this.operators = operators;
        this.accounts = accounts;
        this.directory = directory;
    }

    @Transactional(readOnly = true)
    public List<CompanyResponse> listCompanies() {
        return companies.findAllByOrderByNameAscIdAsc().stream().map(CompanyResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public CompanyResponse getCompany(UUID id) {
        return CompanyResponse.from(findCompany(id));
    }

    /**
     * Registers an active company and its first operator. The company is checked and saved first, so invalid or
     * duplicate data never reaches Keycloak; if the operator's account cannot be created (e.g. its email is taken),
     * the transaction rolls back and no company is left behind.
     */
    public CompanyResponse registerCompany(CompanyRegistrationRequest request) {
        String name = request.name().strip();
        String nif = request.nif().strip();
        ensureUnique(name, nif, null);
        Company company = new Company();
        company.setName(name);
        company.setEmail(request.email().strip());
        company.setNif(nif);
        company.setActive(true);
        companies.saveAndFlush(company);

        accounts.createOperatorAccount(request.operator(), company);
        operators.flush();
        return CompanyResponse.from(company);
    }

    public CompanyResponse updateCompany(UUID id, CompanyRequest request) {
        Company company = findCompany(id);
        String name = request.name().strip();
        String nif = request.nif().strip();
        ensureUnique(name, nif, id);
        company.setName(name);
        company.setEmail(request.email().strip());
        company.setNif(nif);
        companies.flush();
        return CompanyResponse.from(company);
    }

    /** Activates or deactivates the company and the accounts of its operators. */
    public CompanyResponse setActive(UUID id, boolean active) {
        Company company = findCompany(id);
        if (company.isActive() == active) {
            return CompanyResponse.from(company);
        }
        company.setActive(active);
        companies.flush();

        List<String> changed = new ArrayList<>();
        RollbackActions.onRollback("restore the operators of company " + id,
            () -> changed.forEach(account -> directory.setEnabled(account, !active)));
        for (Operator operator : operators.findByCompanyId(id)) {
            String account = operator.getUser().getExternalId();
            directory.setEnabled(account, active);
            changed.add(account);
        }
        return CompanyResponse.from(company);
    }

    private Company findCompany(UUID id) {
        return companies.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("No company with id " + id + "."));
    }

    private void ensureUnique(String name, String nif, UUID id) {
        boolean nameTaken = id == null
            ? companies.existsByNameIgnoreCase(name)
            : companies.existsByNameIgnoreCaseAndIdNot(name, id);
        if (nameTaken) {
            throw new DuplicateResourceException("A company named " + name + " already exists.");
        }
        boolean nifTaken = id == null ? companies.existsByNif(nif) : companies.existsByNifAndIdNot(nif, id);
        if (nifTaken) {
            throw new DuplicateResourceException("A company with the NIF " + nif + " already exists.");
        }
    }
}
