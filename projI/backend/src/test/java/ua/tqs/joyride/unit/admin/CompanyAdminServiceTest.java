package ua.tqs.joyride.unit.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.dto.admin.CompanyRegistrationRequest;
import ua.tqs.joyride.dto.admin.CompanyRequest;
import ua.tqs.joyride.dto.admin.CompanyResponse;
import ua.tqs.joyride.dto.admin.OperatorAccountRequest;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.exception.DuplicateResourceException;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.identity.AccountDirectory;
import ua.tqs.joyride.repository.operator.CompanyRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.service.admin.AccountAdminService;
import ua.tqs.joyride.service.admin.CompanyAdminService;

/** Companies managed by an admin (SCRUM-48), with Keycloak and the database replaced by mocks. */
@ExtendWith(MockitoExtension.class)
class CompanyAdminServiceTest {

    private static final OperatorAccountRequest OPERATOR =
        new OperatorAccountRequest("operator@example.test", "Test", "Operator", "temporary-1");

    @Mock
    private CompanyRepository companies;
    @Mock
    private OperatorRepository operators;
    @Mock
    private AccountAdminService accounts;
    @Mock
    private AccountDirectory directory;

    private CompanyAdminService service;

    @BeforeEach
    void setUp() {
        service = new CompanyAdminService(companies, operators, accounts, directory);
    }

    @Test
    void listsTheCompaniesByName() {
        when(companies.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(company("A", true), company("B", false)));

        assertThat(service.listCompanies()).extracting(CompanyResponse::name).containsExactly("A", "B");
    }

    @Test
    void unknownCompanyIsNotFound() {
        UUID id = UUID.randomUUID();
        when(companies.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getCompany(id))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasMessage("No company with id " + id + ".");
    }

    @Test
    void registersAnActiveCompanyWithItsFirstOperator() {
        CompanyResponse created = service.registerCompany(
            new CompanyRegistrationRequest(" Ria Tours ", " ria@example.test ", "999999990", OPERATOR));

        ArgumentCaptor<Company> saved = ArgumentCaptor.forClass(Company.class);
        verify(companies).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Ria Tours");
        assertThat(saved.getValue().getEmail()).isEqualTo("ria@example.test");
        assertThat(saved.getValue().getNif()).isEqualTo("999999990");
        assertThat(saved.getValue().isActive()).isTrue();
        verify(accounts).createOperatorAccount(OPERATOR, saved.getValue());
        assertThat(created.name()).isEqualTo("Ria Tours");
        assertThat(created.active()).isTrue();
    }

    @Test
    void duplicateNameCreatesNothing() {
        when(companies.existsByNameIgnoreCase("Ria Tours")).thenReturn(true);
        CompanyRegistrationRequest request =
            new CompanyRegistrationRequest("Ria Tours", "ria@example.test", "999999990", OPERATOR);

        assertThatThrownBy(() -> service.registerCompany(request))
            .isInstanceOf(DuplicateResourceException.class)
            .hasMessage("A company named Ria Tours already exists.");
        verify(companies, never()).saveAndFlush(any());
        verify(accounts, never()).createOperatorAccount(any(), any());
    }

    @Test
    void duplicateNifCreatesNothing() {
        when(companies.existsByNif("999999990")).thenReturn(true);
        CompanyRegistrationRequest request =
            new CompanyRegistrationRequest("Ria Tours", "ria@example.test", "999999990", OPERATOR);

        assertThatThrownBy(() -> service.registerCompany(request))
            .isInstanceOf(DuplicateResourceException.class)
            .hasMessage("A company with the NIF 999999990 already exists.");
        verify(accounts, never()).createOperatorAccount(any(), any());
    }

    @Test
    void editsACompany() {
        Company company = company("Old", true);
        when(companies.findById(company.getId())).thenReturn(Optional.of(company));

        CompanyResponse edited = service.updateCompany(company.getId(),
            new CompanyRequest(" New ", " new@example.test ", "123456789"));

        assertThat(edited.name()).isEqualTo("New");
        assertThat(company.getEmail()).isEqualTo("new@example.test");
        assertThat(company.getNif()).isEqualTo("123456789");
    }

    @Test
    void editingToTheNameOfAnotherCompanyIsRefused() {
        Company company = company("Old", true);
        when(companies.findById(company.getId())).thenReturn(Optional.of(company));
        when(companies.existsByNameIgnoreCaseAndIdNot("Taken", company.getId())).thenReturn(true);
        CompanyRequest request = new CompanyRequest("Taken", "a@example.test", "123456789");

        assertThatThrownBy(() -> service.updateCompany(company.getId(), request))
            .isInstanceOf(DuplicateResourceException.class);
        assertThat(company.getName()).isEqualTo("Old");
    }

    @Test
    void editingToTheNifOfAnotherCompanyIsRefused() {
        Company company = company("Old", true);
        when(companies.findById(company.getId())).thenReturn(Optional.of(company));
        when(companies.existsByNifAndIdNot("123456789", company.getId())).thenReturn(true);
        CompanyRequest request = new CompanyRequest("Old", "a@example.test", "123456789");

        assertThatThrownBy(() -> service.updateCompany(company.getId(), request))
            .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void deactivatingACompanyDeactivatesItsOperators() {
        Company company = company("Ria Tours", true);
        when(companies.findById(company.getId())).thenReturn(Optional.of(company));
        when(operators.findByCompanyId(company.getId())).thenReturn(List.of(operator("op-1"), operator("op-2")));

        CompanyResponse result = service.setActive(company.getId(), false);

        assertThat(result.active()).isFalse();
        verify(directory).setEnabled("op-1", false);
        verify(directory).setEnabled("op-2", false);
    }

    @Test
    void reactivatingACompanyReactivatesItsOperators() {
        Company company = company("Ria Tours", false);
        when(companies.findById(company.getId())).thenReturn(Optional.of(company));
        when(operators.findByCompanyId(company.getId())).thenReturn(List.of(operator("op-1")));

        service.setActive(company.getId(), true);

        assertThat(company.isActive()).isTrue();
        verify(directory).setEnabled("op-1", true);
    }

    @Test
    void sameStatusChangesNothing() {
        Company company = company("Ria Tours", true);
        when(companies.findById(company.getId())).thenReturn(Optional.of(company));

        service.setActive(company.getId(), true);

        verify(directory, never()).setEnabled(anyString(), anyBoolean());
    }

    private static Company company(String name, boolean active) {
        Company company = new Company();
        ReflectionTestUtils.setField(company, "id", UUID.randomUUID());
        company.setName(name);
        company.setActive(active);
        return company;
    }

    private static Operator operator(String externalId) {
        User user = new User();
        user.setExternalId(externalId);
        Operator operator = new Operator();
        operator.setUser(user);
        return operator;
    }
}
