package ua.tqs.joyride.service.health;

/**
 * The parts of the platform whose health the admin monitors (SCRUM-46). The values must match the CHECK constraint on
 * {@code component_outage.component}. The telemetry simulator joins them when it exists (planned).
 */
public enum SystemComponent {
    BACKEND("Backend API"),
    DATABASE("Database"),
    KEYCLOAK("Keycloak"),
    PAYMENT_GATEWAY("Payment gateway");

    private final String displayName;

    SystemComponent(String displayName) {
        this.displayName = displayName;
    }

    /** How the web UI and the notifications name it. */
    public String displayName() {
        return displayName;
    }
}
