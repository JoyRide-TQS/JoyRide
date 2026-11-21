package ua.tqs.joyride.unit.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;

import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.operator.Company;
import ua.tqs.joyride.entity.operator.Operator;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;
import ua.tqs.joyride.security.CurrentUser;
import ua.tqs.joyride.security.KeycloakCurrentUserProvider;
import ua.tqs.joyride.security.Role;

@ExtendWith(MockitoExtension.class)
class KeycloakCurrentUserProviderTest {

    private static final String SUB = "kc-7";
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000007");
    private static final UUID COMPANY_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

    @Mock
    private UserRepository userRepository;

    @Mock
    private OperatorRepository operatorRepository;

    @InjectMocks
    private KeycloakCurrentUserProvider provider;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void authenticatedUserComesFromTheAccessToken() {
        logIn("TOURIST");

        assertThat(provider.authenticatedUser().externalId()).isEqualTo(SUB);
        assertThat(provider.authenticatedUser().email()).isEqualTo("caller@example.test");
        assertThat(provider.authenticatedUser().roles()).containsExactly(Role.TOURIST);
    }

    @Test
    void operatorGetsTheirUserAndCompanyIds() {
        logIn("OPERATOR");
        when(userRepository.findByExternalId(SUB)).thenReturn(Optional.of(user()));
        when(operatorRepository.findById(USER_ID)).thenReturn(Optional.of(operatorOf(company())));

        CurrentUser current = provider.currentUser();

        assertThat(current.userId()).isEqualTo(USER_ID);
        assertThat(current.companyId()).isEqualTo(COMPANY_ID);
        assertThat(current.hasRole(Role.OPERATOR)).isTrue();
        assertThat(current.hasRole(Role.ADMIN)).isFalse();
    }

    @Test
    void operatorWithoutCompanyYetHasNoCompanyId() {
        logIn("OPERATOR");
        when(userRepository.findByExternalId(SUB)).thenReturn(Optional.of(user()));
        when(operatorRepository.findById(USER_ID)).thenReturn(Optional.of(operatorOf(null)));

        assertThat(provider.currentUser().companyId()).isNull();
    }

    @Test
    void touristHasNoCompanyId() {
        logIn("TOURIST");
        when(userRepository.findByExternalId(SUB)).thenReturn(Optional.of(user()));
        when(operatorRepository.findById(USER_ID)).thenReturn(Optional.empty());

        assertThat(provider.currentUser().companyId()).isNull();
    }

    @Test
    void callerWithoutJoyRideAccountIsReported() {
        logIn("TOURIST");
        when(userRepository.findByExternalId(SUB)).thenReturn(Optional.empty());

        assertThatThrownBy(provider::currentUser).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void requestWithoutAccessTokenIsNotAuthenticated() {
        assertThatThrownBy(provider::authenticatedUser).isInstanceOf(AuthenticationCredentialsNotFoundException.class);

        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("someone", "n/a"));
        assertThatThrownBy(provider::currentUser).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
    }

    private static void logIn(String role) {
        Jwt token = Jwt.withTokenValue("t").header("alg", "none")
            .subject(SUB)
            .claim("email", "caller@example.test")
            .claim("realm_access", Map.of("roles", List.of(role)))
            .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token));
    }

    private static User user() {
        User user = new User();
        user.setExternalId(SUB);
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return user;
    }

    private static Company company() {
        Company company = new Company();
        ReflectionTestUtils.setField(company, "id", COMPANY_ID);
        return company;
    }

    private static Operator operatorOf(Company company) {
        Operator operator = new Operator();
        operator.setCompany(company);
        return operator;
    }
}
