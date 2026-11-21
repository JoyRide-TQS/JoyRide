package ua.tqs.joyride.support;

import java.time.Instant;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * Replaces the application's {@code CurrentUserProvider} with {@link TestCurrentUserProvider} in tests, and
 * the signature check against Keycloak with one that accepts only {@link TestCurrentUserProvider#BEARER_TOKEN}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestCurrentUserConfiguration {

    @Bean
    @Primary
    TestCurrentUserProvider testCurrentUserProvider() {
        return new TestCurrentUserProvider();
    }

    @Bean
    JwtDecoder jwtDecoder() {
        return token -> {
            if (!TestCurrentUserProvider.BEARER_TOKEN.equals(token)) {
                throw new BadJwtException("Unknown token");
            }
            return Jwt.withTokenValue(token)
                .header("alg", "none")
                .subject("test-user")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        };
    }
}
