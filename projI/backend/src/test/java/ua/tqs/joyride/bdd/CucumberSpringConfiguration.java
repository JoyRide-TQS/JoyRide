package ua.tqs.joyride.bdd;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import io.cucumber.spring.CucumberContextConfiguration;

import ua.tqs.joyride.TestcontainersConfiguration;
import ua.tqs.joyride.support.TestCurrentUserConfiguration;

/**
 * The Spring context shared by every scenario: the whole application on a random port, with PostgreSQL in
 * Testcontainers and a test identity provider.
 */
@CucumberContextConfiguration
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestCurrentUserConfiguration.class})
public class CucumberSpringConfiguration {
}
