package ua.tqs.joyride.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

import ua.tqs.joyride.TestcontainersConfiguration;

/**
 * Meta-annotation for API integration tests that run against the real Spring Security chain, MockMvc and PostgreSQL
 * while sharing one Spring ApplicationContext and one PostgreSQL Testcontainer.
 * <p>
 * Add {@code @Transactional} on the test class for automatic rollback; omit it only when testing real transaction
 * commits, {@code afterCommit} hooks, or concurrent requests (and clean up explicitly in {@code @AfterEach}).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, ApiTestConfiguration.class})
@ExtendWith(ApiTestResetExtension.class)
public @interface ApiIntegrationTest {
}
