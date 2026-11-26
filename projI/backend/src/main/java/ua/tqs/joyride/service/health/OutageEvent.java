package ua.tqs.joyride.service.health;

import java.time.Instant;

/**
 * A component went down or came back (SCRUM-46 AC5), as {@link OutageHistory} records it.
 *
 * @param down   true when it went down, false when it answers again
 * @param at     when it happened
 * @param reason why it went down; null when it came back
 */
public record OutageEvent(SystemComponent component, boolean down, Instant at, String reason) {
}
