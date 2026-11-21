package ua.tqs.joyride.bdd;

import static io.cucumber.junit.platform.engine.Constants.GLUE_PROPERTY_NAME;

import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectClasspathResource;
import org.junit.platform.suite.api.Suite;

/**
 * Runs every Gherkin scenario in src/test/resources/features with Failsafe (named *IT: it needs Docker).
 * Reports: target/cucumber-reports (junit-platform.properties), imported into Xray by CI.
 */
@Suite
@IncludeEngines("cucumber")
@SelectClasspathResource("features")
@ConfigurationParameter(key = GLUE_PROPERTY_NAME, value = "ua.tqs.joyride.bdd")
class CucumberIT {
}
