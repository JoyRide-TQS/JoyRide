package ua.tqs.joyride.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import ua.tqs.joyride.e2e.pages.AdminPages;
import ua.tqs.joyride.e2e.pages.KeycloakAuthPage;
import ua.tqs.joyride.e2e.pages.OperatorPages;
import ua.tqs.joyride.e2e.pages.TouristPages;
import ua.tqs.joyride.e2e.support.AccessibilityAudit;
import ua.tqs.joyride.e2e.support.BaseE2EIT;
import ua.tqs.joyride.e2e.support.E2eApiFixtures;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededCompany;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededDriver;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededHub;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededTrip;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededVehicle;
import ua.tqs.joyride.e2e.support.E2eEnvironment;

/**
 * The main pages have no serious or critical accessibility problem that axe-core can find (SCRUM-451): those of the
 * tourist (NFR9), and those of the operator and the admin (a decision of the team). Each page is checked with data in
 * it, as an empty page hides most problems.
 */
class AccessibilityE2EIT extends BaseE2EIT {

    private static final BigDecimal TRIP_PRICE = new BigDecimal("25.00");

    private final AccessibilityAudit audit = new AccessibilityAudit();

    @Test
    @DisplayName("The tourist's main pages have no serious accessibility problems")
    void touristPages() {
        SeededCompany company = fixtures.registerCompanyWithReadyOperator("Salt Pans Tours");
        SeededHub hub = fixtures.createHub(company.operatorToken(), "Rossio Hub");
        SeededTrip booked = bookableTrip(company, hub, "Salt Pans Walk", 3);
        SeededTrip planned = bookableTrip(company, hub, "Old Town Ride", 4);
        KeycloakAuthPage auth = new KeycloakAuthPage(page, baseUrl());
        TouristPages tourist = new TouristPages(page, baseUrl());

        page.navigate(baseUrl() + "/");
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1))).isVisible();
        audit.check("Home", page);

        auth.openLoginFromHome();
        assertThat(auth.signInButton()).isVisible();
        audit.check("Login", page);

        auth.openSignUpFromHome();
        assertThat(auth.registerButton()).isVisible();
        audit.check("Sign-up", page);
        auth.registerTourist(E2eApiFixtures.uniqueEmail("a11y"), "Rita", "Sample", "1995-06-15",
                E2eApiFixtures.randomPassword());

        assertThat(tourist.tripLink(booked.title())).isVisible();
        audit.check("Trip search", page);

        tourist.openTripFromSearch(planned.title());
        assertThat(tourist.bookingPanel()).isVisible();
        audit.check("Trip details", page);

        tourist.addTripToItinerary();
        assertThat(tourist.itineraryTrips()).containsText(planned.title());
        audit.check("Itinerary", page);

        page.navigate(baseUrl() + "/tourist/trips/" + booked.id());
        tourist.bookSelectedSeats(1);
        tourist.goToCartFromConfirmation();
        assertThat(tourist.cartItemsSection()).containsText(booked.title());
        audit.check("Cart", page);

        UUID paymentId = tourist.startCheckoutAndReadPaymentId(1);
        assertThat(tourist.paymentSection()).containsText("fake payment gateway");
        audit.check("Payment", page);

        tourist.openAcceptedCheckoutResult(paymentId);
        fixtures.confirmFakePayment(paymentId, TRIP_PRICE.movePointRight(2).longValueExact());
        assertThat(tourist.paymentSection()).containsText("Payment confirmed");
        audit.check("Payment confirmed", page);

        tourist.openMyBookings();
        assertThat(tourist.bookingsSection()).containsText(booked.title());
        assertThat(tourist.chargesAside()).containsText("Payment");
        audit.check("My bookings", page);

        audit.assertPassed();
    }

    @Test
    @DisplayName("The operator's main pages have no serious accessibility problems")
    void operatorPages() {
        SeededCompany company = fixtures.registerCompanyWithReadyOperator("Dunes Fleet");
        SeededHub hub = fixtures.createHub(company.operatorToken(), "Dunes Hub");
        SeededTrip trip = bookableTrip(company, hub, "Dunes Loop", 2);
        SeededVehicle faulty = fixtures.createAvailableVehicle(company.operatorToken(), hub.id(), "ACC", 4);
        KeycloakAuthPage auth = new KeycloakAuthPage(page, baseUrl());
        OperatorPages operator = new OperatorPages(page);

        auth.openLoginFromHome();
        auth.submitCredentials(company.operatorEmail(), company.operatorPassword());
        assertThat(operator.upcomingTripsSection()).containsText(trip.title());
        audit.check("Dashboard", page);

        operator.navigateTo("Trips");
        assertThat(operator.pageRegion("Your trips")).containsText(trip.title());
        audit.check("Trips", page);
        operator.openCreateTripForm();
        assertThat(operator.createTripDialog().getByLabel("Title")).isVisible();
        audit.check("Create a trip", page);
        page.keyboard().press("Escape");

        operator.navigateTo("Vehicles");
        String ticketTitle = "Loose mirror " + E2eApiFixtures.shortId();
        operator.openMaintenanceTicket(faulty.code(), ticketTitle, "Left side", "High");
        assertThat(operator.vehicleRow(faulty.code())).containsText("In maintenance");
        audit.check("Vehicles", page);

        operator.navigateTo("Maintenance");
        assertThat(operator.ticketRow(ticketTitle)).containsText("Open");
        audit.check("Maintenance", page);

        operator.navigateTo("Hubs");
        assertThat(page.getByRole(AriaRole.MAIN)).containsText(hub.name());
        audit.check("Hubs", page);

        operator.navigateTo("Drivers");
        assertThat(page.getByRole(AriaRole.MAIN)).containsText("Nuno Sample");
        audit.check("Drivers", page);

        audit.assertPassed();
    }

    @Test
    @DisplayName("The admin's main pages have no serious accessibility problems")
    void adminPages() {
        SeededCompany company = fixtures.registerCompanyWithReadyOperator("Audit Rides");
        KeycloakAuthPage auth = new KeycloakAuthPage(page, baseUrl());
        AdminPages admin = new AdminPages(page);

        auth.openLoginFromHome();
        auth.submitCredentials(E2eEnvironment.adminEmail(), E2eEnvironment.adminPassword());
        assertThat(admin.companyRow(company.companyName())).isVisible();
        audit.check("Companies", page);

        admin.navigateTo("Accounts");
        assertThat(admin.accountsSection().getByRole(AriaRole.TABLE)).isVisible();
        audit.check("Accounts", page);

        admin.navigateTo("Health");
        assertThat(admin.componentRow("Backend API")).isVisible();
        audit.check("System health", page);

        audit.assertPassed();
    }

    /** A trip tourists can find and book: it has a vehicle and a driver. */
    private SeededTrip bookableTrip(SeededCompany company, SeededHub hub, String title, int daysAhead) {
        SeededVehicle vehicle = fixtures.createAvailableVehicle(company.operatorToken(), hub.id(), "VAN", 4);
        SeededDriver driver = fixtures.registerDriver(company.operatorToken(), "Nuno", "Sample");
        SeededTrip trip = fixtures.createScheduledTrip(
                company.operatorToken(), hub.id(), title, daysAhead, 4, TRIP_PRICE);
        fixtures.assignTrip(company.operatorToken(), trip.id(), vehicle.id(), driver.id());
        return trip;
    }
}
