package ua.tqs.joyride.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ua.tqs.joyride.e2e.pages.KeycloakAuthPage;
import ua.tqs.joyride.e2e.pages.TouristPages;
import ua.tqs.joyride.e2e.support.BaseE2EIT;
import ua.tqs.joyride.e2e.support.E2eApiFixtures;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededCompany;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededDriver;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededHub;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededTrip;
import ua.tqs.joyride.e2e.support.E2eApiFixtures.SeededVehicle;

/**
 * End-to-end tourist journey across nginx, the React SPA, Keycloak self-registration, the Spring Boot API, PostgreSQL
 * and signed webhook confirmation (SCRUM-58, SCRUM-59, SCRUM-61, SCRUM-62, SCRUM-68; BR1, BR15, BR16, BR24).
 */
class TouristBookingJourneyE2EIT extends BaseE2EIT {

    private static final BigDecimal TRIP_PRICE = new BigDecimal("25.00");
    private static final long TRIP_PRICE_CENTS = 2500L;

    @Test
    @DisplayName("Adult tourist signs up via Keycloak, books a trip, confirms payment and cancels with a 100% refund")
    void touristSignsUpBooksPaysAndCancelsWithFullRefund() {
        // Arrange isolated company, fleet, driver and assigned bookable trip (>24h ahead for BR16 100% refund)
        SeededCompany company = fixtures.registerCompanyWithReadyOperator("Lagoon Rides");
        SeededHub hub = fixtures.createHub(company.operatorToken(), "Cais Fonte Nova");
        SeededVehicle vehicle = fixtures.createAvailableVehicle(company.operatorToken(), hub.id(), "TUK", 4);
        SeededDriver driver = fixtures.registerDriver(company.operatorToken(), "Ines", "Mendes");
        SeededTrip trip = fixtures.createScheduledTrip(
                company.operatorToken(), hub.id(), "Aveiro Canals Tour", 3, 4, TRIP_PRICE);
        fixtures.assignTrip(company.operatorToken(), trip.id(), vehicle.id(), driver.id());

        String touristEmail = E2eApiFixtures.uniqueEmail("tourist");
        String touristPassword = E2eApiFixtures.randomPassword();

        KeycloakAuthPage auth = new KeycloakAuthPage(page, baseUrl());
        TouristPages tourist = new TouristPages(page, baseUrl());

        // 1. Self-register as an adult tourist on Keycloak and return authenticated to /tourist
        auth.openSignUpFromHome();
        auth.registerTourist(touristEmail, "Sofia", "Sample", "1995-06-15", touristPassword);

        assertThat(tourist.searchHeading()).isVisible();
        assertThat(auth.header()).containsText("Sofia Sample");

        // 2. Find the assigned trip in search results, reserve 1 seat (15-min hold, BR15) and open the cart
        tourist.openTripFromSearch(trip.title());
        tourist.bookSelectedSeats(1);

        assertThat(tourist.bookingPanel()).containsText("Seats reserved");
        tourist.goToCartFromConfirmation();

        assertThat(tourist.cartItemsSection()).containsText(trip.title());

        // 3. Start checkout, confirm the fake-gateway notice, then deliver the signed payment_intent.succeeded webhook
        UUID paymentId = tourist.startCheckoutAndReadPaymentId(1);
        assertThat(tourist.paymentSection()).containsText("fake payment gateway");

        tourist.openAcceptedCheckoutResult(paymentId);
        fixtures.confirmFakePayment(paymentId, TRIP_PRICE_CENTS);

        assertThat(tourist.paymentSection()).containsText("Payment confirmed");
        assertThat(tourist.paymentSection()).containsText(trip.title());
        // Confirmed bookings receive an alphanumeric boarding code (BR24)
        assertThat(tourist.paymentSection().locator(".font-mono")).containsText(Pattern.compile("[A-Z0-9-]{6,}"));

        // 4. Inspect "My bookings", cancel >24h before departure, and verify the 100% refund is recorded
        tourist.openMyBookings();
        assertThat(tourist.bookingsSection()).containsText(trip.title());
        assertThat(tourist.chargesAside()).containsText("Payment");

        tourist.cancelActiveBooking(trip.title());

        assertThat(tourist.bookingsSection()).containsText("No upcoming trips");
        assertThat(tourist.chargesAside()).containsText("Refund 100%");
    }
}
