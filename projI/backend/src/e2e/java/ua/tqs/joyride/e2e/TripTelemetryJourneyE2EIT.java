package ua.tqs.joyride.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;

import ua.tqs.joyride.e2e.pages.KeycloakAuthPage;
import ua.tqs.joyride.e2e.pages.OperatorPages;
import ua.tqs.joyride.e2e.pages.TouristPages;
import ua.tqs.joyride.e2e.support.BaseE2EIT;
import ua.tqs.joyride.e2e.support.E2eApiFixtures;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededCompany;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededDriver;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededHub;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededTrip;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededVehicle;

/**
 * A booked trip from the tourist's, the operator's and the fleet simulator's sides (SCRUM-57, SCRUM-429, SCRUM-432):
 * before the operator starts it the tourist sees it starting late; once started the simulator unlocks the vehicle and
 * rides it along the trip's route, which both the operator and the tourist see; once ended the tourist's booking
 * completes and the vehicle is locked again.
 */
class TripTelemetryJourneyE2EIT extends BaseE2EIT {

    /**
     * Longer than Playwright's 5 s default, and only here, for what waits on the clock or the simulator: the trip's
     * scheduled start (up to 2 min), a reading (every 10 s) and the pages' refresh (5 to 30 s).
     */
    private static final Duration CLOCK = Duration.ofMinutes(3);
    private static final LocatorAssertions.ContainsTextOptions SIMULATOR_WAIT =
            new LocatorAssertions.ContainsTextOptions().setTimeout(Duration.ofSeconds(90).toMillis());
    private static final Pattern COORDINATES = Pattern.compile("-?\\d+\\.\\d{5}, -?\\d+\\.\\d{5}");

    @Test
    @DisplayName("A tourist sees the vehicle of their trip ride its route once the operator starts it")
    void aStartedTripsVehicleRidesItsRouteForTheOperatorAndTheTourist() {
        // Bookings close at departure and a trip may be short, so a trip can start within two minutes
        SeededCompany company = fixtures.registerCompanyWithReadyOperator("Route Fleet");
        String token = company.operatorToken();
        fixtures.setRules(token, 0, 1);
        SeededHub hub = fixtures.createHubOpenNow(token, "Route Hub");
        SeededVehicle vehicle = fixtures.createAvailableVehicle(token, hub.id(), "RTE", 4);
        SeededDriver driver = fixtures.registerDriver(token, "Duarte", "Ramos");
        Instant start = Instant.now().plus(Duration.ofMinutes(2)).truncatedTo(ChronoUnit.MINUTES);
        SeededTrip trip = fixtures.createTripStartingAt(token, hub.id(), "Route Tour", start, Duration.ofMinutes(20),
                4, new BigDecimal("9.00"));
        fixtures.assignTrip(token, trip.id(), vehicle.id(), driver.id());

        // The tourist books and pays
        BrowserContext touristContext = newIsolatedContext();
        Page touristPage = touristContext.newPage();
        TouristPages tourist = new TouristPages(touristPage, baseUrl());
        KeycloakAuthPage touristAuth = new KeycloakAuthPage(touristPage, baseUrl());
        touristAuth.openSignUpFromHome();
        touristAuth.registerTourist(E2eApiFixtures.uniqueEmail("tourist"), "Sofia", "Sample", "1995-06-15",
                E2eApiFixtures.randomPassword());
        tourist.openTripFromSearch(trip.title());
        tourist.bookSelectedSeats(1);
        assertThat(tourist.bookingPanel()).containsText("Seats reserved");
        tourist.goToCartFromConfirmation();
        UUID paymentId = tourist.startCheckoutAndReadPaymentId(1);
        tourist.openAcceptedCheckoutResult(paymentId);
        fixtures.confirmFakePayment(paymentId, 900);
        assertThat(tourist.paymentSection()).containsText("Payment confirmed");
        tourist.openMyBookings();
        assertThat(tourist.bookingsSection()).containsText("Upcoming");

        // The operator waits on the trip's page for its scheduled start, then starts it
        OperatorPages operator = new OperatorPages(page);
        KeycloakAuthPage operatorAuth = new KeycloakAuthPage(page, baseUrl());
        operatorAuth.openLoginFromHome();
        operatorAuth.submitCredentials(company.operatorEmail(), company.operatorPassword());
        operator.navigateTo("Trips");
        operator.openTripByTitle(trip.title());
        assertThat(operator.startTripButton()).isEnabled(
                new LocatorAssertions.IsEnabledOptions().setTimeout(CLOCK.toMillis()));
        assertThat(tourist.bookingsSection()).containsText("Starting late", SIMULATOR_WAIT);
        operator.startTrip(trip.title());
        Instant startedMinute = Instant.now().truncatedTo(ChronoUnit.MINUTES);

        // The tourist sees it under way, with the vehicle on a map
        assertThat(tourist.bookingsSection()).containsText("Under way since", SIMULATOR_WAIT);
        assertThat(tourist.bookingsSection()).containsText("Vehicle position updated", SIMULATOR_WAIT);
        assertThat(tourist.bookingsSection().getByRole(com.microsoft.playwright.options.AriaRole.GROUP,
                new Locator.GetByRoleOptions().setName("Where the vehicle of " + trip.title() + " is now")))
                .isVisible();

        // The operator sees the vehicle unlocked and moving along the route
        operator.navigateTo("Vehicles");
        Locator row = operator.vehicleRow(vehicle.code());
        assertThat(row).containsText("Unlocked", SIMULATOR_WAIT);
        String riding = coordinates(row);
        assertThat(row).not().containsText(riding, SIMULATOR_WAIT);

        // Times are typed to the minute and the end must come after the start, so it ends in a later minute at the
        // earliest. The operator ends it: the tourist's booking completes, and the vehicle is locked again at its hub
        page.waitForCondition(() -> Instant.now().truncatedTo(ChronoUnit.MINUTES).isAfter(startedMinute),
                new Page.WaitForConditionOptions().setTimeout(Duration.ofSeconds(70).toMillis()));
        operator.navigateTo("Trips");
        operator.openTripByTitle(trip.title());
        operator.endTrip(trip.title());
        tourist.openPastBookings();
        assertThat(tourist.bookingsSection()).containsText("Ended at", SIMULATOR_WAIT);
        operator.navigateTo("Vehicles");
        assertThat(row).containsText("Locked", new LocatorAssertions.ContainsTextOptions().setTimeout(
                CLOCK.toMillis()));
    }

    private static String coordinates(Locator row) {
        java.util.regex.Matcher matcher = COORDINATES.matcher(row.innerText());
        if (!matcher.find()) {
            throw new AssertionError("No coordinates in the vehicle's row: " + row.innerText());
        }
        return matcher.group();
    }
}
