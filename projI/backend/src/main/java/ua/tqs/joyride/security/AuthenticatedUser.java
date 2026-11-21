package ua.tqs.joyride.security;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The person behind an access token, as Keycloak describes them.
 *
 * @param externalId id of the user in Keycloak (the {@code sub} claim)
 * @param email      email the user signed up with; may be null if the token lacks the {@code email} scope
 * @param firstName  {@code given_name} claim, may be null
 * @param lastName   {@code family_name} claim, may be null
 * @param birthDate  {@code birthdate} claim (ISO date, asked on sign-up); null if missing or not a valid date
 * @param roles      JoyRide roles in the token
 */
public record AuthenticatedUser(
        String externalId, String email, String firstName, String lastName, LocalDate birthDate, Set<Role> roles) {

    public AuthenticatedUser {
        roles = Set.copyOf(roles);
    }

    public static AuthenticatedUser from(Jwt token) {
        return new AuthenticatedUser(
            token.getSubject(),
            token.getClaimAsString("email"),
            token.getClaimAsString("given_name"),
            token.getClaimAsString("family_name"),
            parseDate(token.getClaimAsString("birthdate")),
            Role.fromToken(token));
    }

    private static LocalDate parseDate(String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
