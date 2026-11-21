package ua.tqs.joyride.security;

import java.util.UUID;

/**
 * The logged-in user, as services see it.
 *
 * @param userId    the user's id
 * @param companyId the company of an operator; {@code null} for a user who is not an operator
 */
public record CurrentUser(UUID userId, UUID companyId) {
}
