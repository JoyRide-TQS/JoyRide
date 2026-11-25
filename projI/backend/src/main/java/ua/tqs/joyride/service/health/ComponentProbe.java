package ua.tqs.joyride.service.health;

/**
 * Checks whether one component of the platform answers (SCRUM-46). The adapters in {@code adapter.health} implement it
 * for the database, Keycloak and the payment gateway; {@link SystemHealthService} times each check and runs them all
 * at once.
 */
public interface ComponentProbe {

    SystemComponent component();

    /**
     * Returns when the component answered as expected and throws when it did not. The exception is never shown: the
     * admin sees the reason {@link HealthRules#reasonOf} gives for it, so a message with a URL or a secret never
     * reaches them. Throw {@link ComponentDownException} to give the reason yourself.
     */
    @SuppressWarnings("java:S112") // whatever the component throws means it is down; HealthRules names the reason
    void probe() throws Exception;
}
