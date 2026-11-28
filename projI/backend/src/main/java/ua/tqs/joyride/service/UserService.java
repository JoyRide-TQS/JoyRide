package ua.tqs.joyride.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.tqs.joyride.dto.CurrentUserResponse;
import ua.tqs.joyride.entity.admin.Admin;
import ua.tqs.joyride.entity.User;
import ua.tqs.joyride.entity.UserProfile;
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

/**
 * Links Keycloak accounts to JoyRide users. Keycloak owns credentials, identity data and roles; JoyRide keeps
 * the link ({@link User}) and one profile per role ({@link Tourist}, {@link Operator}, {@link Admin}), which the
 * rest of the domain refers to (bookings, payments, company). They are created from the roles in the access token
 * the first time the person calls the API with that role; the operator's company is assigned later by an admin.
 * <ul>
 *   <li>BR1: a tourist can register only if they are at least {@value #MINIMUM_TOURIST_AGE} years old
 *       (birth date asked on Keycloak's sign-up page, checked here).</li>
 *   <li>BR2: emails are unique ignoring case; Keycloak enforces it (it stores them in lower case).</li>
 * </ul>
 */
@Service
public class UserService {

    public static final int MINIMUM_TOURIST_AGE = 18;

    private final UserRepository userRepository;
    private final TouristRepository touristRepository;
    private final OperatorRepository operatorRepository;
    private final AdminRepository adminRepository;
    private final Clock clock;

    public UserService(UserRepository userRepository, TouristRepository touristRepository,
            OperatorRepository operatorRepository, AdminRepository adminRepository, Clock clock) {
        this.userRepository = userRepository;
        this.touristRepository = touristRepository;
        this.operatorRepository = operatorRepository;
        this.adminRepository = adminRepository;
        this.clock = clock;
    }

    @Transactional
    public CurrentUserResponse getCurrentUser(AuthenticatedUser authenticated) {
        Optional<User> existing = userRepository.findByExternalId(authenticated.externalId());
        boolean newTourist = authenticated.roles().contains(Role.TOURIST)
            && existing.map(user -> !touristRepository.existsById(user.getId())).orElse(true);
        if (newTourist) {
            checkMinimumAge(authenticated.birthDate());
        }

        User user = existing.orElseGet(() -> register(authenticated));
        if (newTourist) {
            addProfile(user, touristRepository, new Tourist());
        }
        if (authenticated.roles().contains(Role.OPERATOR)) {
            addProfileIfMissing(user, operatorRepository, Operator::new);
        }
        if (authenticated.roles().contains(Role.ADMIN)) {
            addProfileIfMissing(user, adminRepository, Admin::new);
        }

        List<Role> roles = authenticated.roles().stream().sorted().toList();
        return new CurrentUserResponse(
            user.getId(), authenticated.email(), authenticated.firstName(), authenticated.lastName(), roles,
            authenticated.roles().contains(Role.OPERATOR) ? companyOf(user) : null);
    }

    /** The operator's company; null until an admin gives them one. */
    private UUID companyOf(User user) {
        return operatorRepository.findById(user.getId())
            .map(Operator::getCompany)
            .map(Company::getId)
            .orElse(null);
    }

    /** BR1: exactly {@value #MINIMUM_TOURIST_AGE} today is accepted, one day short is refused. */
    private void checkMinimumAge(LocalDate birthDate) {
        if (birthDate == null) {
            throw new BusinessRuleException("A valid birth date is required to register as a tourist.");
        }
        if (birthDate.plusYears(MINIMUM_TOURIST_AGE).isAfter(LocalDate.now(clock))) {
            throw new BusinessRuleException(
                "Tourists must be at least " + MINIMUM_TOURIST_AGE + " years old to register.");
        }
    }

    private static <P extends UserProfile> void addProfileIfMissing(
            User user, JpaRepository<P, UUID> repository, Supplier<P> newProfile) {
        if (!repository.existsById(user.getId())) {
            addProfile(user, repository, newProfile.get());
        }
    }

    private static <P extends UserProfile> void addProfile(User user, JpaRepository<P, UUID> repository, P profile) {
        profile.setUser(user);
        repository.save(profile);
    }

    private User register(AuthenticatedUser authenticated) {
        User user = new User();
        user.setExternalId(authenticated.externalId());
        return userRepository.save(user);
    }
}
