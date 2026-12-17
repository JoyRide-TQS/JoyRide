package ua.tqs.joyride.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.SelectOption;

/**
 * Page object for operator screens: dashboard ({@code /operator/dashboard}), trips and trip assignment
 * ({@code /operator/trips/$tripId}), fleet vehicles ({@code /operator/vehicles}) and maintenance tickets
 * ({@code /operator/maintenance}). Holds locators and actions only; assertions belong in tests (TP04).
 */
public final class OperatorPages {

    private static final Locator.GetByLabelOptions EXACT = new Locator.GetByLabelOptions().setExact(true);

    private final Page page;

    public OperatorPages(Page page) {
        this.page = page;
    }

    public Locator operatorNav() {
        return page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Operator area"));
    }

    public void navigateTo(String pageLabel) {
        operatorNav().getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(pageLabel).setExact(true))
                .click();
    }

    public Locator atAGlanceList() {
        return page.getByRole(AriaRole.LIST, new Page.GetByRoleOptions().setName("At a glance"));
    }

    public Locator atAGlanceCard(String label) {
        return atAGlanceList()
                .getByRole(AriaRole.LINK)
                .filter(new Locator.FilterOptions().setHasText(label));
    }

    public Locator upcomingTripsSection() {
        return page.locator("#future-trips");
    }

    /** Opens a trip's details page by clicking its title link on the dashboard or trips list. */
    public void openTripByTitle(String tripTitle) {
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(tripTitle).setExact(true)).click();
    }

    public Locator pageRegion(String name) {
        return page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName(name));
    }

    public void openCreateTripForm() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create trip").setExact(true)).click();
    }

    public Locator createTripDialog() {
        return page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Create a trip"));
    }

    public Locator crewCard() {
        return page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Vehicle and driver"));
    }

    /** Opens the assignment dialog on a scheduled trip, chooses {@code vehicleId} and {@code driverId}, and saves. */
    public void assignVehicleAndDriver(String tripTitle, String vehicleId, String driverId) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Assign").setExact(true)).click();
        Locator dialog = page.getByRole(
                AriaRole.DIALOG,
                new Page.GetByRoleOptions().setName("Vehicle and driver of " + tripTitle));
        dialog.getByLabel("Vehicle").selectOption(new SelectOption().setValue(vehicleId));
        dialog.getByLabel("Driver").selectOption(new SelectOption().setValue(driverId));
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save").setExact(true)).click();
    }

    /** The "Start trip" button of a trip's page, on only from its scheduled start. */
    public Locator startTripButton() {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Start trip").setExact(true));
    }

    /** Starts the trip on its page now, the time the dialog suggests (SCRUM-57). */
    public void startTrip(String tripTitle) {
        startTripButton().click();
        page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Start " + tripTitle))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Start trip").setExact(true))
                .click();
    }

    /** Ends the trip in progress on its page now, the time the dialog suggests (SCRUM-57). */
    public void endTrip(String tripTitle) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("End trip").setExact(true)).click();
        page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("End " + tripTitle))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("End trip").setExact(true))
                .click();
    }

    /** Opens a maintenance ticket for {@code vehicleCode} on {@code /operator/vehicles} with the chosen priority. */
    public void openMaintenanceTicket(
            String vehicleCode, String title, String description, String priorityLabel) {
        page.getByRole(
                        AriaRole.BUTTON,
                        new Page.GetByRoleOptions()
                                .setName("Open ticket for " + vehicleCode)
                                .setExact(true))
                .click();
        Locator dialog = page.getByRole(
                AriaRole.DIALOG,
                new Page.GetByRoleOptions().setName("Open a maintenance ticket for " + vehicleCode));
        dialog.getByLabel("Title").fill(title);
        if (description != null && !description.isBlank()) {
            dialog.getByLabel("Description", new Locator.GetByLabelOptions().setExact(false)).fill(description);
        }
        dialog.getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName(priorityLabel)).check();
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Open ticket").setExact(true)).click();
    }

    /**
     * Registers a vehicle on {@code /operator/vehicles} through the "Register a vehicle" form. The type, energy type
     * and licence category are the API's values (e.g. {@code TUKTUK}, {@code ELECTRIC}, {@code B}).
     */
    public void registerVehicle(String code, String type, String energyType, String licenceCategory, int seats,
            String hubId) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register vehicle").setExact(true))
                .click();
        Locator dialog = page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName("Register a vehicle"));
        dialog.getByLabel("Code", EXACT).fill(code);
        dialog.getByLabel("Type", EXACT).selectOption(new SelectOption().setValue(type));
        dialog.getByLabel("Energy type", EXACT).selectOption(new SelectOption().setValue(energyType));
        dialog.getByLabel("Required licence", EXACT).selectOption(new SelectOption().setValue(licenceCategory));
        dialog.getByLabel("Seats", EXACT).fill(Integer.toString(seats));
        dialog.getByLabel("Hub", EXACT).selectOption(new SelectOption().setValue(hubId));
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Register vehicle").setExact(true))
                .click();
    }

    /** The energy level bar of a vehicle's row, shown once its telemetry reported a level. */
    public Locator energyLevel(String vehicleCode) {
        return vehicleRow(vehicleCode).getByRole(
                AriaRole.METER, new Locator.GetByRoleOptions().setName("Energy level"));
    }

    public Locator vehicleRow(String vehicleCode) {
        return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(vehicleCode));
    }

    public Locator ticketsSection() {
        return page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Maintenance tickets"));
    }

    public Locator ticketRow(String ticketTitle) {
        return ticketsSection().getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(ticketTitle));
    }

    /** Ticks the "Assigned" checkbox for a ticket on {@code /operator/maintenance} (controlled asynchronously by the API). */
    public void markTicketAssigned(String ticketTitle, String vehicleCode) {
        String label = ticketTitle + " (" + vehicleCode + ") is assigned to a technician";
        ticketsSection().getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName(label).setExact(true))
                .click();
    }

    /** Clicks "Start repair" for an assigned ticket on {@code /operator/maintenance}. */
    public void startTicketRepair(String ticketTitle, String vehicleCode) {
        String label = "Start repair: " + ticketTitle + " (" + vehicleCode + ")";
        ticketsSection().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(label).setExact(true))
                .click();
    }

    /** Closes an in-progress ticket as {@code Repaired} through {@code CloseTicketDialog}. */
    public void closeTicketAsRepaired(String ticketTitle, String vehicleCode) {
        String label = "Close ticket: " + ticketTitle + " (" + vehicleCode + ")";
        ticketsSection().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(label).setExact(true))
                .click();
        Locator dialog = page.getByRole(
                AriaRole.DIALOG,
                new Page.GetByRoleOptions().setName("Close \"" + ticketTitle + "\"?"));
        dialog.getByRole(AriaRole.RADIO, new Locator.GetByRoleOptions().setName("Repaired")).check();
        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Close ticket").setExact(true))
                .click();
    }

    /** Filters {@code /operator/maintenance} by ticket state (e.g. {@code "Closed"}). */
    public void filterTicketsByState(String stateButtonLabel) {
        page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Filter by state"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(stateButtonLabel).setExact(true))
                .click();
    }
}
