package ua.tqs.joyride.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.microsoft.playwright.assertions.LocatorAssertions;

import ua.tqs.joyride.e2e.pages.KeycloakAuthPage;
import ua.tqs.joyride.e2e.pages.OperatorPages;
import ua.tqs.joyride.e2e.support.BaseE2EIT;
import ua.tqs.joyride.e2e.support.E2eApiFixtures;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededCompany;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededHub;

/**
 * A vehicle the operator registers gets telemetry from the fleet simulator, and the vehicles page shows it without
 * being reloaded (SCRUM-264, SCRUM-429): the backend gives the simulator the new vehicle at once, the simulator
 * restarts with it and reports it parked and locked at its hub, and the page asks again while it waits.
 */
class VehicleTelemetryJourneyE2EIT extends BaseE2EIT {

    /**
     * Longer than Playwright's 5 s default, and only here: the simulator restarts (about 5 s), reports on its next tick
     * (every 10 s) and the page asks again 5 s later at most. It also waits while another vehicle is on a trip.
     */
    private static final LocatorAssertions.ContainsTextOptions SIMULATOR_WAIT =
            new LocatorAssertions.ContainsTextOptions().setTimeout(60_000);

    @Test
    @DisplayName("A vehicle the operator registers shows its position, lock and energy level from the simulator")
    void registeredVehicleShowsItsTelemetryWithoutReloading() {
        SeededCompany company = fixtures.registerCompanyWithReadyOperator("Ria Fleet");
        SeededHub hub = fixtures.createHub(company.operatorToken(), "Rossio Hub");
        String code = ("TEL-" + E2eApiFixtures.shortId()).toUpperCase();

        KeycloakAuthPage auth = new KeycloakAuthPage(page, baseUrl());
        OperatorPages operator = new OperatorPages(page);
        auth.openLoginFromHome();
        auth.submitCredentials(company.operatorEmail(), company.operatorPassword());
        operator.navigateTo("Vehicles");

        operator.registerVehicle(code, "TUKTUK", "ELECTRIC", "B", 4, hub.id().toString());

        assertThat(operator.vehicleRow(code)).containsText("Inactive");
        // The simulator places a new vehicle at its hub, parked and locked; the lock shows only with a position
        assertThat(operator.vehicleRow(code)).containsText("Locked", SIMULATOR_WAIT);
        assertThat(operator.vehicleRow(code)).containsText("Updated");
        assertThat(operator.vehicleRow(code)).not().containsText("No position");
        assertThat(operator.energyLevel(code)).isVisible();
    }
}
