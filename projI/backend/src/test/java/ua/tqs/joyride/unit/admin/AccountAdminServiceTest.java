package ua.tqs.joyride.unit.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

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
import ua.tqs.joyride.security.AuthenticatedUser;
import ua.tqs.joyride.security.CurrentUserProvider;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.admin.AccountAdminService;

/** Accounts and roles managed by an admin (SCRUM-48), with Keycloak and the database replaced by mocks. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AccountAdminServiceTest {

    private static final String ADMIN_ID = "admin-account";
    private static final String ACCOUNT_ID = "other-account";
    /** "Today" is 2026-12-01 in Lisbon. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T09:00:00Z"), ZoneId.of("Europe/Lisbon"));

    @Mock
    private AccountDirectory directory;
    @Mock
    private UserRepository users;
    @Mock
    private OperatorRepository operators;
    @Mock
    private CompanyRepository companies;
    @Mock
    private CurrentUserProvider currentUser;

    private AccountAdminService service;
    private Company activeCompany;
    private Company inactiveCompany;

    @BeforeEach
    void setUp() {
        service = new AccountAdminService(directory, users, operators, companies, currentUser, CLOCK);
        when(currentUser.authenticatedUser()).thenReturn(
            new AuthenticatedUser(ADMIN_ID, "admin@example.test", "Test", "Admin", null, Set.of(Role.ADMIN)));
        activeCompany = company("Company A", true);
        inactiveCompany = company("Company B", false);
        when(companies.findById(activeCompany.getId())).thenReturn(Optional.of(activeCompany));
        when(companies.findById(inactiveCompany.getId())).thenReturn(Optional.of(inactiveCompany));
        when(operators.findByExternalIds(anyCollection())).thenReturn(List.of());
        when(users.save(any(User.class))).thenAnswer(invocation -> withId(invocation.getArgument(0)));
    }

    @Test
    void listsAPageOfAccountsWithTheCompanyOfEachOperator() {
        DirectoryAccount operator = account("op", Set.of(Role.OPERATOR), null, true);
        DirectoryAccount tourist = account("tourist", Set.of(Role.TOURIST), null, true);
        when(directory.listAccounts("text", 40, 20)).thenReturn(new AccountPage(List.of(operator, tourist), 42));
        when(operators.findByExternalIds(List.of("op", "tourist")))
            .thenReturn(List.of(operatorOf("op", activeCompany), operatorOf("tourist", null)));

        AccountPageResponse page = service.listAccounts("text", 2, 20);

        assertThat(page.total()).isEqualTo(42);
        assertThat(page.page()).isEqualTo(2);
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.items()).extracting(AccountResponse::id).containsExactly("op", "tourist");
        assertThat(page.items().get(0).companyId()).isEqualTo(activeCompany.getId());
        assertThat(page.items().get(0).companyName()).isEqualTo("Company A");
        assertThat(page.items().get(1).companyId()).isNull();
    }

    @Test
    void emptyPageReadsNoCompanies() {
        when(directory.listAccounts(null, 0, 20)).thenReturn(new AccountPage(List.of(), 0));

        assertThat(service.listAccounts(null, 0, 20).items()).isEmpty();
        verify(operators, never()).findByExternalIds(anyCollection());
    }

    /** A former operator keeps their profile but is not shown with a company. */
    @Test
    void companyIsOnlyShownForOperators() {
        when(directory.findAccount(ACCOUNT_ID)).thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.ADMIN), null, true)));
        when(operators.findByExternalIds(List.of(ACCOUNT_ID))).thenReturn(List.of(operatorOf(ACCOUNT_ID, activeCompany)));

        assertThat(service.getAccount(ACCOUNT_ID).companyId()).isNull();
    }

    @Test
    void unknownAccountIsNotFound() {
        when(directory.findAccount("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getAccount("missing"))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessage("No account with id missing.");
    }

    @Test
    void createsAnOperatorLinkedToTheirCompany() {
        when(directory.createAccount(any())).thenReturn(ACCOUNT_ID);
        when(directory.findAccount(ACCOUNT_ID))
            .thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.OPERATOR), null, true)));
        when(users.findByExternalId(ACCOUNT_ID)).thenReturn(Optional.empty());

        service.createAccount(new AccountRequest(" new@example.test ", " Test ", " Operator ", "temporary-1",
            Set.of(Role.OPERATOR), activeCompany.getId()));

        ArgumentCaptor<NewAccount> created = ArgumentCaptor.forClass(NewAccount.class);
        verify(directory).createAccount(created.capture());
        assertThat(created.getValue().email()).isEqualTo("new@example.test");
        assertThat(created.getValue().firstName()).isEqualTo("Test");
        assertThat(created.getValue().roles()).containsExactly(Role.OPERATOR);
        assertThat(created.getValue().toString()).doesNotContain("temporary-1");
        ArgumentCaptor<Operator> linked = ArgumentCaptor.forClass(Operator.class);
        verify(operators).save(linked.capture());
        assertThat(linked.getValue().getCompany()).isEqualTo(activeCompany);
        assertThat(linked.getValue().getUser().getExternalId()).isEqualTo(ACCOUNT_ID);
    }

    @Test
    void createsAnAdminWithoutCompany() {
        when(directory.createAccount(any())).thenReturn(ACCOUNT_ID);
        when(directory.findAccount(ACCOUNT_ID)).thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.ADMIN), null, true)));

        AccountResponse created = service.createAccount(
            new AccountRequest("admin2@example.test", "Test", "Admin", "temporary-1", Set.of(Role.ADMIN), null));

        assertThat(created.roles()).containsExactly(Role.ADMIN);
        verify(operators, never()).save(any());
    }

    @Test
    void touristsAreNotCreatedByTheAdmin() {
        AccountRequest request = new AccountRequest("t@example.test", "Test", "Tourist", "temporary-1",
            Set.of(Role.TOURIST), null);

        assertThatThrownBy(() -> service.createAccount(request))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("Tourists sign up themselves");
        verify(directory, never()).createAccount(any());
    }

    @Test
    void operatorNeedsACompany() {
        AccountRequest request = new AccountRequest("o@example.test", "Test", "Operator", "temporary-1",
            Set.of(Role.OPERATOR), null);

        assertThatThrownBy(() -> service.createAccount(request))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessage("An operator must belong to a company: choose one.");
        verify(directory, never()).createAccount(any());
    }

    @Test
    void operatorOfAnUnknownCompanyIsNotCreated() {
        UUID unknown = UUID.randomUUID();
        when(companies.findById(unknown)).thenReturn(Optional.empty());
        AccountRequest request = new AccountRequest("o@example.test", "Test", "Operator", "temporary-1",
            Set.of(Role.OPERATOR), unknown);

        assertThatThrownBy(() -> service.createAccount(request)).isInstanceOf(ResourceNotFoundException.class);
        verify(directory, never()).createAccount(any());
    }

    @Test
    void operatorOfADeactivatedCompanyIsNotCreated() {
        AccountRequest request = new AccountRequest("o@example.test", "Test", "Operator", "temporary-1",
            Set.of(Role.OPERATOR), inactiveCompany.getId());

        assertThatThrownBy(() -> service.createAccount(request))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("Company B is deactivated");
        verify(directory, never()).createAccount(any());
    }

    /** The account already has a JoyRide user and operator profile (e.g. a former operator): they are reused. */
    @Test
    void operatorAccountOfACompanyReusesTheExistingProfile() {
        User user = withId(new User());
        user.setExternalId(ACCOUNT_ID);
        Operator operator = new Operator();
        operator.setUser(user);
        when(directory.createAccount(any())).thenReturn(ACCOUNT_ID);
        when(users.findByExternalId(ACCOUNT_ID)).thenReturn(Optional.of(user));
        when(operators.findById(user.getId())).thenReturn(Optional.of(operator));

        String id = service.createOperatorAccount(
            new OperatorAccountRequest("o@example.test", "Test", "Operator", "temporary-1"), activeCompany);

        assertThat(id).isEqualTo(ACCOUNT_ID);
        assertThat(operator.getCompany()).isEqualTo(activeCompany);
        verify(users, never()).save(any());
    }

    @Test
    void updatesTheProfileInKeycloak() {
        when(directory.findAccount(ACCOUNT_ID)).thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.ADMIN), null, true)));

        service.updateProfile(ACCOUNT_ID, new AccountProfileRequest(" new@example.test ", "New", "Name"));

        verify(directory).updateProfile(ACCOUNT_ID, "new@example.test", "New", "Name");
    }

    @Test
    void profileOfAnUnknownAccountIsNotUpdated() {
        when(directory.findAccount("missing")).thenReturn(Optional.empty());
        AccountProfileRequest request = new AccountProfileRequest("a@example.test", "A", "B");

        assertThatThrownBy(() -> service.updateProfile("missing", request)).isInstanceOf(ResourceNotFoundException.class);
        verify(directory, never()).updateProfile(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void makesAnAccountAnOperatorOfACompany() {
        when(directory.findAccount(ACCOUNT_ID)).thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.ADMIN), null, true)));
        when(users.findByExternalId(ACCOUNT_ID)).thenReturn(Optional.empty());

        service.setRoles(ACCOUNT_ID, new AccountRolesRequest(Set.of(Role.OPERATOR), activeCompany.getId()));

        verify(directory).setRoles(ACCOUNT_ID, Set.of(Role.OPERATOR));
        verify(operators).save(any(Operator.class));
    }

    @Test
    void operatorRoleNeedsAnActiveCompany() {
        when(directory.findAccount(ACCOUNT_ID)).thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.ADMIN), null, true)));
        AccountRolesRequest request = new AccountRolesRequest(Set.of(Role.OPERATOR), inactiveCompany.getId());

        assertThatThrownBy(() -> service.setRoles(ACCOUNT_ID, request)).isInstanceOf(BusinessRuleException.class);
        verify(directory, never()).setRoles(anyString(), anySet());
    }

    /** No longer an operator: the profile stays, without a company, so the account sees no company's data. */
    @Test
    void takingAwayTheOperatorRoleUnlinksTheCompany() {
        User user = withId(new User());
        Operator operator = operatorOf(ACCOUNT_ID, activeCompany);
        when(directory.findAccount(ACCOUNT_ID))
            .thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.OPERATOR), null, true)));
        when(users.findByExternalId(ACCOUNT_ID)).thenReturn(Optional.of(user));
        when(operators.findById(user.getId())).thenReturn(Optional.of(operator));

        service.setRoles(ACCOUNT_ID, new AccountRolesRequest(Set.of(Role.ADMIN), null));

        assertThat(operator.getCompany()).isNull();
        verify(directory).setRoles(ACCOUNT_ID, Set.of(Role.ADMIN));
    }

    @Test
    void adminCannotTakeAwayTheirOwnAdminRole() {
        when(directory.findAccount(ADMIN_ID)).thenReturn(Optional.of(account(ADMIN_ID, Set.of(Role.ADMIN), null, true)));
        AccountRolesRequest request = new AccountRolesRequest(Set.of(Role.OPERATOR), activeCompany.getId());

        assertThatThrownBy(() -> service.setRoles(ADMIN_ID, request))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessage("You cannot take away your own ADMIN role.");
        verify(directory, never()).setRoles(anyString(), anySet());
    }

    @Test
    void adminCanAddRolesToTheirOwnAccount() {
        when(directory.findAccount(ADMIN_ID)).thenReturn(Optional.of(
            account(ADMIN_ID, Set.of(Role.ADMIN), LocalDate.of(1990, 3, 1), true)));

        service.setRoles(ADMIN_ID, new AccountRolesRequest(Set.of(Role.ADMIN, Role.TOURIST), null));

        verify(directory).setRoles(ADMIN_ID, Set.of(Role.ADMIN, Role.TOURIST));
    }

    /** BR1: exactly 18 today may become a tourist. */
    @Test
    void accountWhoTurns18TodayCanBecomeATourist() {
        when(directory.findAccount(ACCOUNT_ID)).thenReturn(Optional.of(
            account(ACCOUNT_ID, Set.of(Role.ADMIN), LocalDate.of(2008, 12, 1), true)));

        service.setRoles(ACCOUNT_ID, new AccountRolesRequest(Set.of(Role.TOURIST), null));

        verify(directory).setRoles(ACCOUNT_ID, Set.of(Role.TOURIST));
    }

    /** BR1: one day short of 18 cannot become a tourist. */
    @Test
    void accountOneDayShortOf18CannotBecomeATourist() {
        when(directory.findAccount(ACCOUNT_ID)).thenReturn(Optional.of(
            account(ACCOUNT_ID, Set.of(Role.ADMIN), LocalDate.of(2008, 12, 2), true)));
        AccountRolesRequest request = new AccountRolesRequest(Set.of(Role.TOURIST), null);

        assertThatThrownBy(() -> service.setRoles(ACCOUNT_ID, request))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("BR1");
        verify(directory, never()).setRoles(anyString(), anySet());
    }

    @Test
    void accountWithoutBirthDateCannotBecomeATourist() {
        when(directory.findAccount(ACCOUNT_ID)).thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.ADMIN), null, true)));
        AccountRolesRequest request = new AccountRolesRequest(Set.of(Role.TOURIST, Role.ADMIN), null);

        assertThatThrownBy(() -> service.setRoles(ACCOUNT_ID, request)).isInstanceOf(BusinessRuleException.class);
    }

    /** A tourist keeps the role without a new age check (it was made when they signed up). */
    @Test
    void touristKeepsTheRoleWithoutANewAgeCheck() {
        when(directory.findAccount(ACCOUNT_ID)).thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.TOURIST), null, true)));

        service.setRoles(ACCOUNT_ID, new AccountRolesRequest(Set.of(Role.TOURIST, Role.ADMIN), null));

        verify(directory).setRoles(ACCOUNT_ID, Set.of(Role.TOURIST, Role.ADMIN));
    }

    @Test
    void deactivatesAnAccount() {
        when(directory.findAccount(ACCOUNT_ID)).thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.TOURIST), null, true)));

        service.setEnabled(ACCOUNT_ID, false);

        verify(directory).setEnabled(ACCOUNT_ID, false);
    }

    @Test
    void adminCannotDeactivateThemselves() {
        when(directory.findAccount(ADMIN_ID)).thenReturn(Optional.of(account(ADMIN_ID, Set.of(Role.ADMIN), null, true)));

        assertThatThrownBy(() -> service.setEnabled(ADMIN_ID, false))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessage("You cannot deactivate your own account.");
        verify(directory, never()).setEnabled(anyString(), anyBoolean());
    }

    @Test
    void operatorOfADeactivatedCompanyIsNotActivated() {
        when(directory.findAccount(ACCOUNT_ID))
            .thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.OPERATOR), null, false)));
        when(operators.findByExternalIds(List.of(ACCOUNT_ID))).thenReturn(List.of(operatorOf(ACCOUNT_ID, inactiveCompany)));

        assertThatThrownBy(() -> service.setEnabled(ACCOUNT_ID, true))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("Company B is deactivated");
        verify(directory, never()).setEnabled(anyString(), anyBoolean());
    }

    @Test
    void operatorOfAnActiveCompanyIsActivated() {
        when(directory.findAccount(ACCOUNT_ID))
            .thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.OPERATOR), null, false)));
        when(operators.findByExternalIds(List.of(ACCOUNT_ID))).thenReturn(List.of(operatorOf(ACCOUNT_ID, activeCompany)));

        service.setEnabled(ACCOUNT_ID, true);

        verify(directory).setEnabled(ACCOUNT_ID, true);
    }

    @Test
    void operatorWithoutCompanyIsActivated() {
        when(directory.findAccount(ACCOUNT_ID))
            .thenReturn(Optional.of(account(ACCOUNT_ID, Set.of(Role.OPERATOR), null, false)));

        service.setEnabled(ACCOUNT_ID, true);

        verify(directory).setEnabled(ACCOUNT_ID, true);
    }

    private static DirectoryAccount account(String id, Set<Role> roles, LocalDate birthDate, boolean enabled) {
        return new DirectoryAccount(id, id + "@example.test", "Test", "User", birthDate, enabled, roles);
    }

    private static Company company(String name, boolean active) {
        Company company = withId(new Company());
        company.setName(name);
        company.setActive(active);
        return company;
    }

    private static Operator operatorOf(String externalId, Company company) {
        User user = withId(new User());
        user.setExternalId(externalId);
        Operator operator = new Operator();
        operator.setUser(user);
        operator.setCompany(company);
        return operator;
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
