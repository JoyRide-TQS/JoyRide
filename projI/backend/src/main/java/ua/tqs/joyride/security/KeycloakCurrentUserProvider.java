package ua.tqs.joyride.security;

import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.exception.ResourceNotFoundException;
import ua.tqs.joyride.repository.UserRepository;
import ua.tqs.joyride.repository.operator.OperatorRepository;

/** Adapter of {@link CurrentUserProvider} for Keycloak access tokens, validated by Spring Security. */
@Component
public class KeycloakCurrentUserProvider implements CurrentUserProvider {

    private final UserRepository userRepository;
    private final OperatorRepository operatorRepository;

    public KeycloakCurrentUserProvider(UserRepository userRepository, OperatorRepository operatorRepository) {
        this.userRepository = userRepository;
        this.operatorRepository = operatorRepository;
    }

    @Override
    public AuthenticatedUser authenticatedUser() {
        return AuthenticatedUser.from(token());
    }

    @Override
    public CurrentUser currentUser() {
        Jwt token = token();
        User user = userRepository.findByExternalId(token.getSubject())
            .orElseThrow(() -> new ResourceNotFoundException(
                "No JoyRide account for this login yet; open GET /api/v1/users/me first."));
        var companyId = operatorRepository.findById(user.getId())
            .map(operator -> operator.getCompany() == null ? null : operator.getCompany().getId())
            .orElse(null);
        return new CurrentUser(user.getId(), companyId, Role.fromToken(token));
    }

    private static Jwt token() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt token)) {
            throw new AuthenticationCredentialsNotFoundException("No access token in this request.");
        }
        return token;
    }
}
