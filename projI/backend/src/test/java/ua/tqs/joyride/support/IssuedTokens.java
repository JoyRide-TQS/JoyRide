package ua.tqs.joyride.support;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * In-memory registry of Keycloak-shaped access tokens for API integration tests. Replaces signature validation
 * against Keycloak while running the rest of the real Spring Security chain.
 */
public class IssuedTokens {

    private final Map<String, Jwt> tokens = new ConcurrentHashMap<>();

    public Jwt register(Jwt jwt) {
        tokens.put(jwt.getTokenValue(), jwt);
        return jwt;
    }

    public Jwt decode(String tokenValue) {
        Jwt jwt = tokens.get(tokenValue);
        if (jwt == null) {
            throw new BadJwtException("Unknown token");
        }
        return jwt;
    }

    public void clear() {
        tokens.clear();
    }
}
