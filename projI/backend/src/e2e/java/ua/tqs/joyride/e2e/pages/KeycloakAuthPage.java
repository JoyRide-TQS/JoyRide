package ua.tqs.joyride.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/**
 * Page object for JoyRide's header authentication controls and Keycloak's OIDC login, self-registration and
 * temporary-password update screens (TP04: locators and user actions only, no assertions).
 */
public final class KeycloakAuthPage {

    private final Page page;
    private final String baseUrl;

    public KeycloakAuthPage(Page page, String baseUrl) {
        this.page = page;
        this.baseUrl = baseUrl;
    }

    /** Opens the landing page and clicks the header "Log in" button to enter Keycloak's login screen. */
    public void openLoginFromHome() {
        page.navigate(baseUrl + "/");
        header().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Log in").setExact(true)).click();
    }

    /** Opens the landing page and clicks the header "Sign up" button to enter Keycloak's registration screen. */
    public void openSignUpFromHome() {
        page.navigate(baseUrl + "/");
        header().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Sign up").setExact(true)).click();
    }

    /** Submits credentials on Keycloak's login form. */
    public void submitCredentials(String email, String password) {
        page.getByLabel("Email", new Page.GetByLabelOptions().setExact(false)).fill(email);
        page.locator("#password").fill(password);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Sign In")).click();
    }

    /** Completes Keycloak's first-login password update required action ({@code UPDATE_PASSWORD}). */
    public void updateTemporaryPassword(String newPassword) {
        page.locator("#password-new").fill(newPassword);
        page.locator("#password-confirm").fill(newPassword);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Submit")).click();
    }

    /** Registers a new adult tourist account on Keycloak's self-sign-up form (BR1). */
    public void registerTourist(
            String email, String firstName, String lastName, String birthDateIso, String password) {
        page.getByLabel("Email", new Page.GetByLabelOptions().setExact(false)).fill(email);
        page.locator("#password").fill(password);
        page.locator("#password-confirm").fill(password);
        page.getByLabel("First name", new Page.GetByLabelOptions().setExact(false)).fill(firstName);
        page.getByLabel("Last name", new Page.GetByLabelOptions().setExact(false)).fill(lastName);
        page.getByLabel("Birth date", new Page.GetByLabelOptions().setExact(false)).fill(birthDateIso);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register")).click();
    }

    public Locator signInButton() {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Sign In"));
    }

    public Locator registerButton() {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Register"));
    }

    public Locator header() {
        return page.getByRole(AriaRole.BANNER);
    }
}
