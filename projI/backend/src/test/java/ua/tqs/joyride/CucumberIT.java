package ua.tqs.joyride;

import static io.cucumber.junit.platform.engine.Constants.GLUE_PROPERTY_NAME;

import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectClasspathResource;
import org.junit.platform.suite.api.Suite;

/**
 * Runs the Gherkin scenarios in {@code src/test/resources/features} with Cucumber.
 * Named {@code *IT} so that Failsafe runs it with {@code ./mvnw verify}; its JSON report
 * ({@code target/cucumber-reports/cucumber.json}) is imported into Xray by CI.
 */
@Suite
@IncludeEngines("cucumber")
@SelectClasspathResource("features")
@ConfigurationParameter(key = GLUE_PROPERTY_NAME, value = "ua.tqs.joyride")
class CucumberIT {
}
