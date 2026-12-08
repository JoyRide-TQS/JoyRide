package ua.tqs.joyride.service.health;

/**
 * The parts of the platform whose health the admin monitors (SCRUM-46). The values must match the CHECK constraint on
 * {@code component_outage.component}. The fleet simulator is only watched when the telemetry is on (SCRUM-264).
 */
public enum SystemComponent {
    BACKEND("Backend API"),
    DATABASE("Database"),
    KEYCLOAK("Keycloak"),
    PAYMENT_GATEWAY("Payment gateway"),
    FLEET_SIMULATOR("Fleet simulator");

    private final String displayName;

    SystemComponent(String displayName) {
        this.displayName = displayName;
    }

    /** How the web UI and the notifications name it. */
    public String displayName() {
        return displayName;
    }
}
