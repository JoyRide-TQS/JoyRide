package ua.tqs.joyride;

import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Spring context shared by every Cucumber step definition, with PostgreSQL in Testcontainers.
 */
@CucumberContextConfiguration
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class CucumberSpringConfiguration {
}
