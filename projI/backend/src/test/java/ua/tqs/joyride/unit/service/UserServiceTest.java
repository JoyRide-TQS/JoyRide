package ua.tqs.joyride.unit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.dto.CurrentUserResponse;
import ua.tqs.joyride.entity.admin.Admin;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.entity.tourist.Tourist;
import ua.tqs.joyride.exception.BusinessRuleException;
import ua.tqs.joyride.repository.admin.AdminRepository;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.repository.tourist.TouristRepository;
import ua.tqs.joyride.security.AuthenticatedUser;
import ua.tqs.joyride.security.Role;
import ua.tqs.joyride.service.UserService;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final String EXTERNAL_ID = "kc-123";
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);
    private static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1990, 3, 1);

    @Mock
    private UserRepository userRepository;

    @Mock
    private TouristRepository touristRepository;

    @Mock
    private OperatorRepository operatorRepository;

    @Mock
    private AdminRepository adminRepository;

    private UserService userService;

    @BeforeEach
    void setUp() {
        Clock today = Clock.fixed(ZonedDateTime.of(TODAY.atTime(10, 0), LISBON).toInstant(), LISBON);
        userService = new UserService(userRepository, touristRepository, operatorRepository, adminRepository, today);
    }

    @Test
    void firstCallAfterSignUpCreatesTheUserAndTheirTouristProfile() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(call -> withId(call.getArgument(0)));

        CurrentUserResponse response = userService.getCurrentUser(tourist(ADULT_BIRTH_DATE));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getExternalId()).isEqualTo(EXTERNAL_ID);

        ArgumentCaptor<Tourist> tourist = ArgumentCaptor.forClass(Tourist.class);
        verify(touristRepository).save(tourist.capture());
        assertThat(tourist.getValue().getUser()).isSameAs(saved.getValue());

        assertThat(response.id()).isEqualTo(USER_ID);
        assertThat(response.email()).isEqualTo("tourist@example.test");
        assertThat(response.firstName()).isEqualTo("Test");
        assertThat(response.lastName()).isEqualTo("Tourist");
        assertThat(response.roles()).containsExactly(Role.TOURIST);
    }

    @Test
    void knownTouristIsReturnedWithoutCreatingAnything() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.of(existingUser()));
        when(touristRepository.existsById(USER_ID)).thenReturn(true);

        CurrentUserResponse response = userService.getCurrentUser(tourist(ADULT_BIRTH_DATE));

        verify(userRepository, never()).save(any());
        verify(touristRepository, never()).save(any());
        assertThat(response.id()).isEqualTo(USER_ID);
    }

    @Test
    void knownUserWhoBecomesATouristGetsATouristProfile() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.of(existingUser()));
        when(touristRepository.existsById(USER_ID)).thenReturn(false);

        userService.getCurrentUser(tourist(ADULT_BIRTH_DATE));

        verify(userRepository, never()).save(any());
        verify(touristRepository).save(any(Tourist.class));
    }

    @Test
    void operatorGetsAnOperatorProfileWithoutCompanyAndNeedsNoBirthDate() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(call -> withId(call.getArgument(0)));
        when(operatorRepository.existsById(USER_ID)).thenReturn(false);

        CurrentUserResponse response = userService.getCurrentUser(signedIn(null, Role.OPERATOR));

        ArgumentCaptor<Operator> operator = ArgumentCaptor.forClass(Operator.class);
        verify(operatorRepository).save(operator.capture());
        assertThat(operator.getValue().getUser().getExternalId()).isEqualTo(EXTERNAL_ID);
        assertThat(operator.getValue().getCompany()).isNull();
        verify(touristRepository, never()).save(any());
        verify(adminRepository, never()).save(any());
        assertThat(response.roles()).containsExactly(Role.OPERATOR);
    }

    @Test
    void knownOperatorIsNotCreatedAgain() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.of(existingUser()));
        when(operatorRepository.existsById(USER_ID)).thenReturn(true);

        userService.getCurrentUser(signedIn(null, Role.OPERATOR));

        verify(operatorRepository, never()).save(any());
    }

    @Test
    void anOperatorIsAnsweredWithTheirCompany() { // SCRUM-72: the web UI asks for its company's revenue
        Company company = new Company();
        ReflectionTestUtils.setField(company, "id", UUID.fromString("00000000-0000-0000-0000-0000000000c1"));
        Operator operator = new Operator();
        operator.setCompany(company);
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.of(existingUser()));
        when(operatorRepository.existsById(USER_ID)).thenReturn(true);
        when(operatorRepository.findById(USER_ID)).thenReturn(Optional.of(operator));

        CurrentUserResponse response = userService.getCurrentUser(signedIn(null, Role.OPERATOR));

        assertThat(response.companyId()).isEqualTo(company.getId());
    }

    @Test
    void onlyOperatorsAreAnsweredWithACompany() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.of(existingUser()));
        when(adminRepository.existsById(USER_ID)).thenReturn(true);

        CurrentUserResponse response = userService.getCurrentUser(signedIn(null, Role.ADMIN));

        assertThat(response.companyId()).isNull();
        verify(operatorRepository, never()).findById(any());
    }

    @Test
    void adminGetsAnAdminProfile() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.of(existingUser()));
        when(adminRepository.existsById(USER_ID)).thenReturn(false);

        userService.getCurrentUser(signedIn(null, Role.ADMIN));

        ArgumentCaptor<Admin> admin = ArgumentCaptor.forClass(Admin.class);
        verify(adminRepository).save(admin.capture());
        assertThat(admin.getValue().getUser().getId()).isEqualTo(USER_ID);
        verify(operatorRepository, never()).save(any());
        verify(touristRepository, never()).save(any());
    }

    @Test
    void knownAdminIsNotCreatedAgain() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.of(existingUser()));
        when(adminRepository.existsById(USER_ID)).thenReturn(true);

        userService.getCurrentUser(signedIn(null, Role.ADMIN));

        verify(adminRepository, never()).save(any());
    }

    @Test
    void userWithSeveralRolesGetsAProfilePerRole() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.of(existingUser()));

        userService.getCurrentUser(signedIn(ADULT_BIRTH_DATE, Role.TOURIST, Role.OPERATOR, Role.ADMIN));

        verify(touristRepository).save(any(Tourist.class));
        verify(operatorRepository).save(any(Operator.class));
        verify(adminRepository).save(any(Admin.class));
    }

    @Test
    void rolesAreListedInAFixedOrder() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.of(existingUser()));

        CurrentUserResponse response = userService.getCurrentUser(signedIn(null, Role.ADMIN, Role.OPERATOR));

        assertThat(response.roles()).containsExactly(Role.OPERATOR, Role.ADMIN);
    }

    // BR1: minimum age 18. One day short of 18 is refused; exactly 18 is accepted.

    @Test
    void touristWhoTurns18TodayIsAccepted() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(call -> withId(call.getArgument(0)));

        userService.getCurrentUser(tourist(TODAY.minusYears(18)));

        verify(touristRepository).save(any(Tourist.class));
    }

    @Test
    void touristOneDayShortOf18IsRefusedAndNothingIsSaved() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getCurrentUser(tourist(TODAY.minusYears(18).plusDays(1))))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("at least 18");
        verify(userRepository, never()).save(any());
        verify(touristRepository, never()).save(any());
    }

    @Test
    void touristWithoutBirthDateIsRefused() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getCurrentUser(tourist(null)))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("birth date");
        verify(userRepository, never()).save(any());
    }

    @Test
    void identityDataComesFromKeycloakNotFromTheDatabase() {
        when(userRepository.findByExternalId(EXTERNAL_ID)).thenReturn(Optional.of(existingUser()));
        when(touristRepository.existsById(USER_ID)).thenReturn(true);
        AuthenticatedUser renamedInKeycloak = new AuthenticatedUser(
            EXTERNAL_ID, "renamed@example.test", "New", "Name", ADULT_BIRTH_DATE, Set.of(Role.TOURIST));

        CurrentUserResponse response = userService.getCurrentUser(renamedInKeycloak);

        assertThat(response.email()).isEqualTo("renamed@example.test");
        assertThat(response.firstName()).isEqualTo("New");
        assertThat(response.lastName()).isEqualTo("Name");
    }

    private static AuthenticatedUser tourist(LocalDate birthDate) {
        return signedIn(birthDate, Role.TOURIST);
    }

    private static AuthenticatedUser signedIn(LocalDate birthDate, Role... roles) {
        return new AuthenticatedUser(EXTERNAL_ID, "tourist@example.test", "Test", "Tourist", birthDate, Set.of(roles));
    }

    private static User existingUser() {
        User user = new User();
        user.setExternalId(EXTERNAL_ID);
        return withId(user);
    }

    private static User withId(User user) {
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return user;
    }
}
