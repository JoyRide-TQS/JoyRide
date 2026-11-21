package ua.tqs.joyride.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Replaces the application's {@code CurrentUserProvider} with {@link TestCurrentUserProvider} in tests.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestCurrentUserConfiguration {

    @Bean
    @Primary
    TestCurrentUserProvider testCurrentUserProvider() {
        return new TestCurrentUserProvider();
    }
}
