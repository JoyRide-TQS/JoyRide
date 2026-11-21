package ua.tqs.joyride.bdd;

import static io.cucumber.junit.platform.engine.Constants.GLUE_PROPERTY_NAME;

import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectClasspathResource;
import org.junit.platform.suite.api.Suite;

/**
 * Runs the Gherkin scenarios in {@code src/test/resources/features} (by Failsafe, as they start Spring
 * and Testcontainers). The report goes to {@code target/cucumber-reports}, see junit-platform.properties.
 */
@Suite
@IncludeEngines("cucumber")
@SelectClasspathResource("features")
@ConfigurationParameter(key = GLUE_PROPERTY_NAME, value = "ua.tqs.joyride.bdd")
class CucumberIT {
}
