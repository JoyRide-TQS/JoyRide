package ua.tqs.joyride.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;

import ua.tqs.joyride.e2e.pages.AdminPages;
import ua.tqs.joyride.e2e.pages.KeycloakAuthPage;
import ua.tqs.joyride.e2e.pages.OperatorPages;
import ua.tqs.joyride.e2e.support.BaseE2EIT;
import ua.tqs.joyride.e2e.support.E2eApiFixtures;
import ua.tqs.joyride.e2e.support.E2eEnvironment;

/**
 * End-to-end platform admin journey covering OIDC login, company and first-operator provisioning through Keycloak's
 * admin service account, live system health monitoring across all platform probes, and first-login temporary-password
 * onboarding of the newly created operator (SCRUM-46, SCRUM-48).
 */
class AdminManagementJourneyE2EIT extends BaseE2EIT {

    /**
     * Health samples are cached for up to 30 s and the page polls every 30 s; allow one full refresh past cold startup,
     * and accept Degraded when a probe on a loaded CI runner takes over 2 s.
     */
    private static final double HEALTH_REFRESH_TIMEOUT_MS = 40_000;
    private static final Pattern HEALTHY_BANNER =
            Pattern.compile("Every component (is up|answers, but some are slow)\\.");
    // Playwright's containsText concatenates <th>, <HealthBadge> and <time> textContent without spaces ("Backend APIUpfor 1 min…")
    static final Pattern ANSWERING_COMPONENT = Pattern.compile("(Up|Degraded)\\s*for\\b");

    @Test
    @DisplayName("Admin registers a company with its first operator, checks system health, and the operator logs in")
    void adminRegistersCompanyChecksSystemHealthAndNewOperatorLogsIn() {
        String tag = E2eApiFixtures.shortId();
        String companyName = "Vouga Mobility " + tag;
        String companyEmail = "contact." + tag + "@example.test";
        String companyNif = E2eApiFixtures.uniqueNif();
        String operatorEmail = "first.op." + tag + "@example.test";
        String temporaryPassword = E2eApiFixtures.randomPassword();
        String permanentPassword = E2eApiFixtures.randomPassword();

        KeycloakAuthPage adminAuth = new KeycloakAuthPage(page, baseUrl());
        AdminPages admin = new AdminPages(page);

        // 1. Log in as the platform admin via Keycloak and register a company with its first operator
        adminAuth.openLoginFromHome();
        adminAuth.submitCredentials(E2eEnvironment.adminEmail(), E2eEnvironment.adminPassword());

        assertThat(admin.companiesHeading()).isVisible();

        admin.registerCompanyWithFirstOperator(
                companyName,
                companyEmail,
                companyNif,
                operatorEmail,
                "Marta",
                "Ferreira",
                temporaryPassword);

        assertThat(admin.companyRow(companyName)).containsText("Active");
        assertThat(admin.companyRow(companyName)).containsText(companyNif);

        // 2. Open System health and verify every live platform component answers (Up, or Degraded if > 2 s on cold CI)
        admin.navigateTo("Health");
        assertThat(admin.systemHealthHeading()).isVisible();
        assertThat(admin.overallStatusBanner()).containsText(
                HEALTHY_BANNER,
                new LocatorAssertions.ContainsTextOptions().setTimeout(HEALTH_REFRESH_TIMEOUT_MS));
        assertThat(admin.componentRow("Backend API")).containsText(ANSWERING_COMPONENT);
        assertThat(admin.componentRow("Database")).containsText(ANSWERING_COMPONENT);
        assertThat(admin.componentRow("Keycloak")).containsText(ANSWERING_COMPONENT);
        assertThat(admin.componentRow("Payment gateway")).containsText(ANSWERING_COMPONENT);

        // 3. In an isolated browser session, log in as the new operator, replace the temporary password, and verify access
        try (BrowserContext operatorContext = newIsolatedContext()) {
            Page operatorPage = operatorContext.newPage();
            KeycloakAuthPage operatorAuth = new KeycloakAuthPage(operatorPage, baseUrl());
            OperatorPages operator = new OperatorPages(operatorPage);

            operatorAuth.openLoginFromHome();
            operatorAuth.submitCredentials(operatorEmail, temporaryPassword);
            operatorAuth.updateTemporaryPassword(permanentPassword);

            assertThat(operator.operatorNav()).isVisible();
            assertThat(operator.atAGlanceList()).isVisible();
            assertThat(operatorAuth.header()).containsText("Marta Ferreira");
        }
    }
}
