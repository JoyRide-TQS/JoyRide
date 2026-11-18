package ua.tqs.joyride;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import org.springframework.context.ApplicationContext;

/**
 * Steps of the smoke scenario that checks the Cucumber and Xray setup.
 */
public class SmokeSteps {

    private final ApplicationContext context;

    public SmokeSteps(ApplicationContext context) {
        this.context = context;
    }

    @Given("the JoyRide backend is started")
    public void theBackendIsStarted() {
        assertThat(context).isNotNull();
    }

    @Then("the application context contains the JoyRide application")
    public void theContextContainsTheApplication() {
        assertThat(context.getBeansOfType(JoyrideApplication.class)).isNotEmpty();
    }
}
