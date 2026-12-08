package ua.tqs.joyride.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.math.BigDecimal;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ua.tqs.joyride.e2e.pages.KeycloakAuthPage;
import ua.tqs.joyride.e2e.pages.OperatorPages;
import ua.tqs.joyride.e2e.support.BaseE2EIT;
import ua.tqs.joyride.e2e.support.E2eApiFixtures;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededCompany;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededDriver;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededHub;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededTrip;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededVehicle;

/**
 * End-to-end operator journey covering dashboard attention warnings, trip vehicle/driver assignment making a trip
 * bookable by tourists, and the full maintenance ticket lifecycle from opening to SLA-met repair closure
 * (SCRUM-54, SCRUM-56, SCRUM-66, SCRUM-67, SCRUM-69; BR29, BR30).
 */
class OperatorOperationsJourneyE2EIT extends BaseE2EIT {

    @Test
    @DisplayName("Operator assigns an unassigned trip from the dashboard and completes a vehicle maintenance lifecycle")
    void operatorAssignsScheduledTripAndCompletesMaintenanceLifecycle() {
        SeededCompany company = fixtures.registerCompanyWithReadyOperator("Costa Fleet");
        SeededHub hub = fixtures.createHub(company.operatorToken(), "Barra Hub");
        SeededVehicle tripVehicle = fixtures.createAvailableVehicle(company.operatorToken(), hub.id(), "FLT", 4);
        SeededVehicle maintVehicle = fixtures.createAvailableVehicle(company.operatorToken(), hub.id(), "MNT", 4);
        SeededDriver driver = fixtures.registerDriver(company.operatorToken(), "Duarte", "Ramos");
        SeededTrip unassignedTrip = fixtures.createScheduledTrip(
                company.operatorToken(), hub.id(), "Lighthouse Coastal Loop", 2, 4, new BigDecimal("18.00"));

        KeycloakAuthPage auth = new KeycloakAuthPage(page, baseUrl());
        OperatorPages operator = new OperatorPages(page);

        // 1. Log in as the company's operator via Keycloak and verify dashboard flags the unassigned trip
        auth.openLoginFromHome();
        auth.submitCredentials(company.operatorEmail(), company.operatorPassword());

        assertThat(operator.atAGlanceCard("Without vehicle or driver")).containsText("1");
        assertThat(operator.atAGlanceCard("Without vehicle or driver"))
                .hasClass(Pattern.compile(".*\\bborder-brand-yellow\\b.*"));
        assertThat(operator.upcomingTripsSection()).containsText(unassignedTrip.title());

        // 2. Open the unassigned trip, verify it is hidden from tourists, assign vehicle + driver, and verify visibility
        operator.openTripByTitle(unassignedTrip.title());
        assertThat(operator.crewCard()).containsText("Tourists don't see this trip yet");

        operator.assignVehicleAndDriver(
                unassignedTrip.title(), tripVehicle.id().toString(), driver.id().toString());

        assertThat(operator.crewCard()).containsText(tripVehicle.code());
        assertThat(operator.crewCard()).containsText(driver.fullName());
        assertThat(operator.crewCard()).containsText("Tourists can find and book this trip.");

        // 3. Open a High-priority maintenance ticket on the second vehicle and verify it enters maintenance
        String ticketTitle = "Brake inspection " + E2eApiFixtures.shortId();
        operator.navigateTo("Vehicles");
        assertThat(operator.vehicleRow(maintVehicle.code())).containsText("Available");

        operator.openMaintenanceTicket(
                maintVehicle.code(), ticketTitle, "Front brake squeaking under load", "High");

        assertThat(operator.vehicleRow(maintVehicle.code())).containsText("In maintenance");

        // 4. Advance the ticket through OPEN -> ASSIGNED -> IN_PROGRESS -> CLOSED (Repaired) on /operator/maintenance
        operator.navigateTo("Maintenance");
        assertThat(operator.ticketRow(ticketTitle)).containsText("Open");

        operator.markTicketAssigned(ticketTitle, maintVehicle.code());
        assertThat(operator.ticketRow(ticketTitle)).containsText("Assigned");

        operator.startTicketRepair(ticketTitle, maintVehicle.code());
        assertThat(operator.ticketRow(ticketTitle)).containsText("In progress");

        operator.closeTicketAsRepaired(ticketTitle, maintVehicle.code());

        operator.filterTicketsByState("Closed");
        assertThat(operator.ticketRow(ticketTitle)).containsText("Repaired");
        assertThat(operator.ticketRow(ticketTitle)).containsText("SLA met");

        // Closing the vehicle's last open ticket as repaired returns it to service (BR30)
        operator.navigateTo("Vehicles");
        assertThat(operator.vehicleRow(maintVehicle.code())).containsText("Available");
    }
}
