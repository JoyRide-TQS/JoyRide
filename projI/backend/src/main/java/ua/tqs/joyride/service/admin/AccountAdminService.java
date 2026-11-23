package ua.tqs.joyride.service.admin;

import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.admin.AccountPageResponse;
import ua.tqs.joyride.dto.admin.AccountProfileRequest;
import ua.tqs.joyride.dto.admin.AccountRequest;
import ua.tqs.joyride.dto.admin.AccountResponse;
import ua.tqs.joyride.dto.admin.AccountRolesRequest;
import ua.tqs.joyride.dto.admin.OperatorAccountRequest;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.identity.AccountDirectory;
import ua.tqs.joyride.identity.AccountPage;
import ua.tqs.joyride.identity.DirectoryAccount;
import ua.tqs.joyride.identity.NewAccount;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.UserService;

/**
 * Accounts and roles, managed by an admin (SCRUM-48). Keycloak owns the accounts (identity data, roles, whether they
 * may log in), reached only through the {@link AccountDirectory} port; JoyRide keeps the link of each operator to
 * their company ({@code operator.company_id}), which decides which data they see (BR3).
 * <ul>
 *   <li>Admins create operators and admins; tourists sign up themselves.</li>
 *   <li>An operator always belongs to an active company.</li>
 *   <li>BR1: the TOURIST role is only given to an account whose birth date shows they are 18 or older.</li>
 *   <li>An admin cannot take away their own ADMIN role nor deactivate their own account, so the platform never
 *       loses its last admin by mistake.</li>
 * </ul>
 */
@Service
@Transactional
public class AccountAdminService {

    private final AccountDirectory directory;
    private final UserRepository users;
    private final OperatorRepository operators;
    private final CompanyRepository companies;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    public AccountAdminService(AccountDirectory directory, UserRepository users, OperatorRepository operators,
            CompanyRepository companies, CurrentUserProvider currentUser, Clock clock) {
        this.directory = directory;
        this.users = users;
        this.operators = operators;
        this.companies = companies;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AccountPageResponse listAccounts(String search, int page, int size) {
        AccountPage found = directory.listAccounts(search, page * size, size);
        Map<String, Company> companyByAccount = companiesOf(found.accounts().stream().map(DirectoryAccount::id).toList());
        List<AccountResponse> items = found.accounts().stream()
            .map(account -> toResponse(account, companyByAccount.get(account.id())))
            .toList();
        return new AccountPageResponse(items, found.total(), page, size);
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccount(String id) {
        DirectoryAccount account = findAccount(id);
        return toResponse(account, companiesOf(List.of(id)).get(id));
    }

    /** Creates an operator or admin account; the person changes the temporary password at their first login. */
    public AccountResponse createAccount(AccountRequest request) {
        Set<Role> roles = EnumSet.copyOf(request.roles());
        if (roles.contains(Role.TOURIST)) {
            throw new BusinessRuleException("Tourists sign up themselves; create operators and admins only.");
        }
        Company company = roles.contains(Role.OPERATOR) ? activeCompany(request.companyId()) : null;
        String id = create(new NewAccount(request.email().strip(), request.firstName().strip(),
            request.lastName().strip(), request.temporaryPassword(), roles));
        if (company != null) {
            linkOperator(id, company);
        }
        return getAccount(id);
    }

    /**
     * Creates the account of an operator of {@code company}, as part of the company's registration: if the
     * registration fails afterwards, the account is deleted again.
     */
    public String createOperatorAccount(OperatorAccountRequest request, Company company) {
        String id = create(new NewAccount(request.email().strip(), request.firstName().strip(),
            request.lastName().strip(), request.temporaryPassword(), Set.of(Role.OPERATOR)));
        linkOperator(id, company);
        return id;
    }

    public AccountResponse updateProfile(String id, AccountProfileRequest request) {
        findAccount(id);
        directory.updateProfile(id, request.email().strip(), request.firstName().strip(), request.lastName().strip());
        return getAccount(id);
    }

    public AccountResponse setRoles(String id, AccountRolesRequest request) {
        DirectoryAccount account = findAccount(id);
        Set<Role> roles = EnumSet.copyOf(request.roles());
        if (isCaller(id) && !roles.contains(Role.ADMIN)) {
            throw new BusinessRuleException("You cannot take away your own ADMIN role.");
        }
        if (roles.contains(Role.TOURIST) && !account.roles().contains(Role.TOURIST)) {
            checkTouristAge(account.birthDate());
        }
        if (roles.contains(Role.OPERATOR)) {
            linkOperator(id, activeCompany(request.companyId()));
        } else {
            unlinkOperator(id);
        }
        operators.flush();

        Set<Role> previous = account.roles();
        directory.setRoles(id, roles);
        RollbackActions.onRollback("restore the roles of " + id, () -> directory.setRoles(id, previous));
        return getAccount(id);
    }

    public AccountResponse setEnabled(String id, boolean enabled) {
        DirectoryAccount account = findAccount(id);
        if (!enabled && isCaller(id)) {
            throw new BusinessRuleException("You cannot deactivate your own account.");
        }
        if (enabled && account.roles().contains(Role.OPERATOR)) {
            Company company = companiesOf(List.of(id)).get(id);
            if (company != null && !company.isActive()) {
                throw new BusinessRuleException(
                    "The company " + company.getName() + " is deactivated: activate the company first.");
            }
        }
        directory.setEnabled(id, enabled);
        RollbackActions.onRollback("restore the status of " + id, () -> directory.setEnabled(id, account.enabled()));
        return getAccount(id);
    }

    private String create(NewAccount account) {
        String id = directory.createAccount(account);
        RollbackActions.onRollback("delete the new account " + id, () -> directory.deleteAccount(id));
        return id;
    }

    private DirectoryAccount findAccount(String id) {
        return directory.findAccount(id)
            .orElseThrow(() -> new ResourceNotFoundException("No account with id " + id + "."));
    }

    private Company activeCompany(UUID companyId) {
        if (companyId == null) {
            throw new BusinessRuleException("An operator must belong to a company: choose one.");
        }
        Company company = companies.findById(companyId)
            .orElseThrow(() -> new ResourceNotFoundException("No company with id " + companyId + "."));
        if (!company.isActive()) {
            throw new BusinessRuleException(
                "The company " + company.getName() + " is deactivated: activate it before adding operators.");
        }
        return company;
    }

    /** Links the account to its company, creating its JoyRide user and operator profile if it has none yet. */
    private void linkOperator(String externalId, Company company) {
        User user = users.findByExternalId(externalId).orElseGet(() -> {
            User created = new User();
            created.setExternalId(externalId);
            return users.save(created);
        });
        Operator operator = operators.findById(user.getId()).orElseGet(() -> {
            Operator created = new Operator();
            created.setUser(user);
            return created;
        });
        operator.setCompany(company);
        operators.save(operator);
    }

    /** No longer an operator: the profile stays (other data may point to it), without a company. */
    private void unlinkOperator(String externalId) {
        users.findByExternalId(externalId)
            .flatMap(user -> operators.findById(user.getId()))
            .ifPresent(operator -> operator.setCompany(null));
    }

    private Map<String, Company> companiesOf(List<String> externalIds) {
        if (externalIds.isEmpty()) {
            return Map.of();
        }
        return operators.findByExternalIds(externalIds).stream()
            .filter(operator -> operator.getCompany() != null)
            .collect(Collectors.toMap(operator -> operator.getUser().getExternalId(), Operator::getCompany,
                (first, second) -> first));
    }

    private boolean isCaller(String id) {
        return id.equals(currentUser.authenticatedUser().externalId());
    }

    /** BR1, as on sign-up (UserService): exactly 18 today is accepted, one day short is refused. */
    private void checkTouristAge(LocalDate birthDate) {
        if (birthDate == null || birthDate.plusYears(UserService.MINIMUM_TOURIST_AGE).isAfter(LocalDate.now(clock))) {
            throw new BusinessRuleException("Only accounts with a birth date showing they are at least "
                + UserService.MINIMUM_TOURIST_AGE + " years old can be tourists (BR1).");
        }
    }

    private static AccountResponse toResponse(DirectoryAccount account, Company company) {
        // Only operators are shown with a company
        Company shown = account.roles().contains(Role.OPERATOR) ? company : null;
        return new AccountResponse(account.id(), account.email(), account.firstName(), account.lastName(),
            account.enabled(), account.roles().stream().sorted().toList(),
            shown == null ? null : shown.getId(), shown == null ? null : shown.getName());
    }
}
