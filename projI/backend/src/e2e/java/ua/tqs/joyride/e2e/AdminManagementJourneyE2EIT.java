package ua.tqs.joyride.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;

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

        // 2. Open System health and verify every live platform component reports Up
        admin.navigateTo("Health");
        assertThat(admin.systemHealthHeading()).isVisible();
        assertThat(admin.overallStatusBanner()).containsText("Every component is up.");
        assertThat(admin.componentRow("Backend API")).containsText("Up");
        assertThat(admin.componentRow("Database")).containsText("Up");
        assertThat(admin.componentRow("Keycloak")).containsText("Up");
        assertThat(admin.componentRow("Payment gateway")).containsText("Up");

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
