package ua.tqs.joyride.e2e.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/**
 * Page object for platform admin screens: companies ({@code /admin/companies}) and system health
 * ({@code /admin/health}). Holds locators and actions only; assertions belong in tests (TP04).
 */
public final class AdminPages {

    private final Page page;

    public AdminPages(Page page) {
        this.page = page;
    }

    public Locator adminNav() {
        return page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Admin"));
    }

    public void navigateTo(String linkLabel) {
        adminNav().getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(linkLabel).setExact(true)).click();
    }

    public Locator companiesHeading() {
        return page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Companies").setExact(true));
    }

    public Locator companiesSection() {
        return page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Companies"));
    }

    public Locator companyRow(String companyName) {
        return companiesSection().getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(companyName));
    }

    public Locator accountsSection() {
        return page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Accounts"));
    }

    /** Opens the "Register a company" dialog and registers a company with its first operator (SCRUM-48). */
    public void registerCompanyWithFirstOperator(
            String companyName,
            String companyEmail,
            String nif,
            String operatorEmail,
            String operatorFirstName,
            String operatorLastName,
            String temporaryPassword) {
        page.getByRole(AriaRole.MAIN)
                .locator("header")
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Register company").setExact(true))
                .click();

        Locator dialog = page.getByRole(
                AriaRole.DIALOG,
                new Page.GetByRoleOptions().setName("Register a company"));
        Locator companyGroup = dialog.getByRole(AriaRole.GROUP, new Locator.GetByRoleOptions().setName("Company"));
        companyGroup.getByLabel("Name", new Locator.GetByLabelOptions().setExact(true)).fill(companyName);
        companyGroup.getByLabel("Contact email", new Locator.GetByLabelOptions().setExact(true)).fill(companyEmail);
        companyGroup.getByLabel("NIF", new Locator.GetByLabelOptions().setExact(false)).fill(nif);

        Locator operatorGroup = dialog.getByRole(
                AriaRole.GROUP, new Locator.GetByRoleOptions().setName("First operator"));
        operatorGroup.getByLabel("Email", new Locator.GetByLabelOptions().setExact(true)).fill(operatorEmail);
        operatorGroup.getByLabel("First name", new Locator.GetByLabelOptions().setExact(true)).fill(operatorFirstName);
        operatorGroup.getByLabel("Last name", new Locator.GetByLabelOptions().setExact(true)).fill(operatorLastName);
        operatorGroup.getByLabel("Temporary password", new Locator.GetByLabelOptions().setExact(false))
                .fill(temporaryPassword);

        dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Register company").setExact(true))
                .click();
    }

    public Locator systemHealthHeading() {
        return page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("System health").setExact(true));
    }

    public Locator overallStatusBanner() {
        return page.getByRole(AriaRole.MAIN).getByRole(AriaRole.STATUS);
    }

    public Locator componentRow(String componentLabel) {
        Locator componentsTable = page.getByRole(AriaRole.TABLE)
                .filter(new Locator.FilterOptions().setHas(
                        page.getByRole(AriaRole.COLUMNHEADER,
                                new Page.GetByRoleOptions().setName("Response time").setExact(true))));
        return componentsTable.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(componentLabel));
    }
}
