package ua.tqs.joyride.e2e.pages;

import java.net.URI;
import java.util.UUID;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/**
 * Page object for tourist screens: trip search ({@code /tourist}), trip booking ({@code /tourist/trips/$tripId}),
 * cart ({@code /tourist/cart}), checkout ({@code /tourist/checkout/$paymentId}) and My bookings
 * ({@code /tourist/bookings}). Holds locators and actions only; assertions belong in tests (TP04).
 */
public final class TouristPages {

    private final Page page;
    private final String baseUrl;

    public TouristPages(Page page, String baseUrl) {
        this.page = page;
        this.baseUrl = baseUrl;
    }

    public Locator searchHeading() {
        return page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Search for trips"));
    }

    public Locator tripLink(String tripTitle) {
        return page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(tripTitle).setExact(true));
    }

    /** Clicks a trip card on the tourist search page to open its booking page. */
    public void openTripFromSearch(String tripTitle) {
        tripLink(tripTitle).click();
    }

    /** Books the currently selected seat count (default 1 seat) in the desktop booking panel. */
    public void bookSelectedSeats(int seats) {
        String label = seats == 1 ? "Book 1 seat" : "Book " + seats + " seats";
        bookingPanel().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(label).setExact(true)).click();
    }

    public Locator bookingPanel() {
        return page.getByRole(AriaRole.COMPLEMENTARY, new Page.GetByRoleOptions().setName("Book this trip"));
    }

    /** Adds the open trip to the tourist's itinerary, which then opens. */
    public void addTripToItinerary() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Add to my itinerary")).click();
        page.waitForURL(url -> url.endsWith("/tourist/itinerary"));
    }

    public Locator itineraryTrips() {
        return page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Trips of your itinerary"));
    }

    /** Follows "Go to cart" from the booking confirmation panel. */
    public void goToCartFromConfirmation() {
        bookingPanel().getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Go to cart")).click();
    }

    public Locator cartItemsSection() {
        return page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Items in your cart"));
    }

    /** Clicks Checkout in the cart's order summary and returns the started {@code paymentId} from the checkout URL. */
    public UUID startCheckoutAndReadPaymentId(int itemCount) {
        page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Order summary"))
                .getByRole(AriaRole.BUTTON,
                        new Locator.GetByRoleOptions().setName("Checkout (" + itemCount + ")").setExact(true))
                .click();
        page.waitForURL(url -> url.contains("/tourist/checkout/"));
        String path = URI.create(page.url()).getPath();
        String idSegment = path.substring(path.lastIndexOf('/') + 1);
        return UUID.fromString(idSegment);
    }

    public Locator paymentSection() {
        return page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Payment"));
    }

    /**
     * Simulates returning to {@code /tourist/checkout/$paymentId?redirect_status=succeeded} so {@code PaymentResult}
     * polls {@code GET /api/v1/payments/{id}} and renders the confirmed booking code once the webhook is processed.
     */
    public void openAcceptedCheckoutResult(UUID paymentId) {
        page.navigate(baseUrl + "/tourist/checkout/" + paymentId + "?redirect_status=succeeded");
    }

    /** Navigates to "My bookings" ({@code /tourist/bookings}) via the tourist area navbar. */
    public void openMyBookings() {
        page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Tourist area"))
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("My bookings").setExact(true))
                .click();
    }

    /** Shows the "Past bookings" tab of My bookings. */
    public void openPastBookings() {
        bookingsSection().getByRole(AriaRole.TAB, new Locator.GetByRoleOptions().setName("Past bookings")).click();
    }

    public Locator bookingsSection() {
        return page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Your bookings"));
    }

    public Locator chargesAside() {
        return page.getByRole(AriaRole.COMPLEMENTARY, new Page.GetByRoleOptions().setName("Payments and charges"));
    }

    /** Opens the cancel confirmation dialog for {@code tripTitle} on My bookings and confirms the cancellation. */
    public void cancelActiveBooking(String tripTitle) {
        bookingsSection()
                .getByRole(AriaRole.BUTTON,
                        new Locator.GetByRoleOptions().setName("Cancel " + tripTitle).setExact(true))
                .click();
        Locator dialog = page.getByRole(AriaRole.DIALOG);
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Cancel booking").setExact(true))
                .click();
    }
}
